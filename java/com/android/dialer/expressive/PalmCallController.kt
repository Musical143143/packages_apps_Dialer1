/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager

/**
 * Runs the front camera while a call is ringing and reports palm accept or decline to [onAction].
 *
 * It does nothing unless: the palm toggle is on, camera permission is already granted, and the
 * phone is not held to the face. It never asks for permission itself, so the permission must be
 * granted to the Dialer app first.
 */
class PalmCallController(
    private val context: Context,
    private val onAction: (PalmAction) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val proximity: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    @Volatile private var nearFace = false
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var hold: PalmGestureHold? = null

    private val proximityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val max = proximity?.maximumRange ?: return
            nearFace = event.values[0] < max
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    /** Starts the camera if all the conditions above are met. Safe to call more than once. */
    @SuppressLint("MissingPermission")
    fun start() {
        if (thread != null) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (!PalmGesturePreferences.isEnabled(prefs)) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(CameraManager::class.java) ?: return
        try {
            val cameraId = frontCameraId(manager) ?: return
            hold = PalmGestureHold(PalmGestureConfig(enabled = true))
            val worker = HandlerThread("palm-camera").also { it.start() }
            thread = worker
            val workerHandler = Handler(worker.looper)
            handler = workerHandler
            proximity?.let { sensorManager?.registerListener(proximityListener, it, SensorManager.SENSOR_DELAY_NORMAL, workerHandler) }
            manager.openCamera(cameraId, deviceCallback, workerHandler)
        } catch (e: Exception) {
            // Camera unavailable or busy: the call screen works exactly as before.
            stop()
        }
    }

    fun stop() {
        sensorManager?.unregisterListener(proximityListener)
        try {
            session?.close()
            device?.close()
            reader?.close()
        } catch (e: Exception) {
            // Closing a camera that is already gone can throw; nothing to recover.
        }
        session = null
        device = null
        reader = null
        hold = null
        handler = null
        thread?.quitSafely()
        thread = null
    }

    private fun frontCameraId(manager: CameraManager): String? = manager.cameraIdList.firstOrNull { id ->
        manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
            CameraCharacteristics.LENS_FACING_FRONT
    }

    private val deviceCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            device = camera
            createSession(camera)
        }
        override fun onDisconnected(camera: CameraDevice) {
            camera.close()
            device = null
        }
        override fun onError(camera: CameraDevice, error: Int) {
            camera.close()
            device = null
            mainHandler.post { stop() }
        }
    }

    private fun createSession(camera: CameraDevice) {
        val imageReader = ImageReader.newInstance(FRAME_WIDTH, FRAME_HEIGHT, ImageFormat.YUV_420_888, 2)
        reader = imageReader
        imageReader.setOnImageAvailableListener({ r -> analyze(r) }, handler)
        camera.createCaptureSession(listOf(imageReader.surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(configured: CameraCaptureSession) {
                session = configured
                val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                request.addTarget(imageReader.surface)
                configured.setRepeatingRequest(request.build(), null, handler)
            }
            override fun onConfigureFailed(failed: CameraCaptureSession) {
                mainHandler.post { stop() }
            }
        }, handler)
    }

    private fun analyze(r: ImageReader) {
        val image = r.acquireLatestImage() ?: return
        try {
            val gesture = PalmHandAnalyzer.classify(buildSkinMask(image))
            val action = hold?.update(gesture, SystemClock.elapsedRealtime())
            if (action != null && !nearFace) {
                mainHandler.post { if (thread != null) onAction(action) }
            }
        } finally {
            image.close()
        }
    }

    /** Samples the camera frame onto the analyzer grid and marks pixels that look like skin. */
    private fun buildSkinMask(image: Image): BooleanArray {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val mask = BooleanArray(PalmHandAnalyzer.GRID_W * PalmHandAnalyzer.GRID_H)
        for (gy in 0 until PalmHandAnalyzer.GRID_H) {
            for (gx in 0 until PalmHandAnalyzer.GRID_W) {
                val x = gx * image.width / PalmHandAnalyzer.GRID_W
                val y = gy * image.height / PalmHandAnalyzer.GRID_H
                val luma = yPlane.buffer.get(y * yPlane.rowStride + x * yPlane.pixelStride).toInt() and 0xFF
                val chromaIndex = (y / 2) * uPlane.rowStride + (x / 2) * uPlane.pixelStride
                val cb = uPlane.buffer.get(chromaIndex).toInt() and 0xFF
                val cr = vPlane.buffer.get((y / 2) * vPlane.rowStride + (x / 2) * vPlane.pixelStride)
                    .toInt() and 0xFF
                // Common YCbCr skin range. Rough, and it varies with skin tone and lighting.
                mask[gy * PalmHandAnalyzer.GRID_W + gx] =
                    luma > 60 && cb in 77..127 && cr in 133..173
            }
        }
        return mask
    }

    private companion object {
        const val FRAME_WIDTH = 320
        const val FRAME_HEIGHT = 240
    }
}
