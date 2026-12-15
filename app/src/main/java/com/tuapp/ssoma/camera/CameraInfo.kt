package com.tuapp.ssoma.camera

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.camera.core.ImageProxy
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat

/**
 * Distancia focal de la cámara trasera dividida entre el lado mayor de la imagen, según los datos
 * del fabricante. Evita tener que calibrar; si no están disponibles usa un valor típico.
 */
fun focalRelativa(context: Context): Double {
    val tipica = 0.78
    return try {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val datos = manager.cameraIdList
            .map { manager.getCameraCharacteristics(it) }
            .firstOrNull {
                it.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return tipica
        val focal = datos.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
        val sensor = datos.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        if (focal == null || sensor == null) return tipica
        val relativa = focal.toDouble() / maxOf(sensor.width, sensor.height)
        if (relativa in 0.4..2.0) relativa else tipica
    } catch (e: CameraAccessException) {
        tipica
    }
}

/** Plano de luminancia girado a vertical. Quien lo recibe debe liberarlo. */
fun ImageProxy.aGris(): Mat {
    val plano = planes[0]
    val origen = Mat(height, width, CvType.CV_8UC1, plano.buffer, plano.rowStride.toLong())
    val destino = Mat()
    when (imageInfo.rotationDegrees) {
        90 -> Core.rotate(origen, destino, Core.ROTATE_90_CLOCKWISE)
        180 -> Core.rotate(origen, destino, Core.ROTATE_180)
        270 -> Core.rotate(origen, destino, Core.ROTATE_90_COUNTERCLOCKWISE)
        else -> origen.copyTo(destino)
    }
    origen.release()
    return destino
}
