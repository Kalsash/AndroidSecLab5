package com.example.lab5_mediastore

import android.content.ContentValues
import android.content.Context
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Date
import kotlin.math.abs

class ExifRepo(
    private val uri: Uri,
    private val context: Context
) {
    private val noInf = "no information"
    private val COORDINATE_DECIMALS = 10

    private fun getExif(): ExifInterface {
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream)
        } ?: throw IOException("Cannot open stream")
    }

    fun getTAG_DATETIME(): String {
        return try {
            getExif().getAttribute(ExifInterface.TAG_DATETIME) ?: noInf
        } catch (e: Exception) {
            noInf
        }
    }

    fun getTAG_GPS_LATITUDE(): String {
        return try {
            val exif = getExif()
            val latitude = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)
            val latRef = exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF)

            if (latitude != null && latRef != null && latitude.contains("/")) {
                // Возвращаем только десятичные градусы для редактирования
                val decimal = parseRationalToDouble(latitude, latRef == "S")
                formatCoordinate(decimal)
            } else {
                noInf
            }
        } catch (e: Exception) {
            ""
        }
    }

    fun getTAG_GPS_LONGITUDE(): String {
        return try {
            val exif = getExif()
            val longitude = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
            val lonRef = exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF)

            if (longitude != null && lonRef != null && longitude.contains("/")) {
                // Возвращаем только десятичные градусы для редактирования
                val decimal = parseRationalToDouble(longitude, lonRef == "W")
                formatCoordinate(decimal)
            } else {
                noInf
            }
        } catch (e: Exception) {
            ""
        }
    }

    fun getTAG_MAKE(): String {
        return try {
            getExif().getAttribute(ExifInterface.TAG_MAKE) ?: noInf
        } catch (e: Exception) {
            noInf
        }
    }

    fun getTAG_MODEL(): String {
        return try {
            getExif().getAttribute(ExifInterface.TAG_MODEL) ?: noInf
        } catch (e: Exception) {
            noInf
        }
    }

    fun saveNewTags(
        navigateBackUri: (Uri) -> Unit,
        TAG_DATETIME: String,
        TAG_GPS_LATITUDE: String, // Ожидается строка типа "55.7558"
        TAG_GPS_LONGITUDE: String, // Ожидается строка типа "37.6173"
        TAG_MAKE: String,
        TAG_MODEL: String
    ) {
        Log.d("ExifRepo", "Saving tags: lat=$TAG_GPS_LATITUDE, lon=$TAG_GPS_LONGITUDE")

        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "tag_maker_${Date().time}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }

        val newUri = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            contentValues
        ) ?: run {
            Log.e("ExifRepo", "Failed to create new URI")
            return
        }

        // Создаем временный файл
        val tempDir = context.cacheDir
        val tempFile = File.createTempFile("temp_image", ".jpg", tempDir)

        try {
            // Копируем оригинальное изображение во временный файл
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            // Читаем и изменяем EXIF временного файла
            val exif = ExifInterface(tempFile)

            // Устанавливаем дату
            if (TAG_DATETIME.isNotBlank() && TAG_DATETIME != noInf) {
                exif.setAttribute(ExifInterface.TAG_DATETIME, TAG_DATETIME)
            }

            // Устанавливаем GPS координаты (преобразуем из десятичных градусов)
            if (TAG_GPS_LATITUDE.isNotBlank()) {
                try {
                    val latDouble = TAG_GPS_LATITUDE.toDouble()
                    val latDms = convertToRational(latDouble)
                    val latRef = if (latDouble >= 0) "N" else "S"

                    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, latDms)
                    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, latRef)

                    Log.d("ExifRepo", "Latitude saved: $latDms, ref: $latRef")
                } catch (e: NumberFormatException) {
                    Log.e("ExifRepo", "Invalid latitude format: $TAG_GPS_LATITUDE")
                    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, null)
                    exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, null)
                }
            } else {
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, null)
            }

            if (TAG_GPS_LONGITUDE.isNotBlank()) {
                try {
                    val lonDouble = TAG_GPS_LONGITUDE.toDouble()
                    val lonDms = convertToRational(lonDouble)
                    val lonRef = if (lonDouble >= 0) "E" else "W"

                    exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, lonDms)
                    exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, lonRef)

                    Log.d("ExifRepo", "Longitude saved: $lonDms, ref: $lonRef")
                } catch (e: NumberFormatException) {
                    Log.e("ExifRepo", "Invalid longitude format: $TAG_GPS_LONGITUDE")
                    exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, null)
                    exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, null)
                }
            } else {
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, null)
                exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, null)
            }

            // Устанавливаем производителя и модель
            if (TAG_MAKE.isNotBlank() && TAG_MAKE != noInf) {
                exif.setAttribute(ExifInterface.TAG_MAKE, TAG_MAKE)
            }
            if (TAG_MODEL.isNotBlank() && TAG_MODEL != noInf) {
                exif.setAttribute(ExifInterface.TAG_MODEL, TAG_MODEL)
            }

            // Сохраняем изменения
            exif.saveAttributes()

            // ПРОВЕРКА: прочитаем обратно что сохранили
            val checkExif = ExifInterface(tempFile)
            val savedLat = checkExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)
            val savedLon = checkExif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)
            Log.d("ExifRepo", "CHECK - Saved latitude: $savedLat")
            Log.d("ExifRepo", "CHECK - Saved longitude: $savedLon")

            if (savedLat != null) {
                val latRef = checkExif.getAttribute(ExifInterface.TAG_GPS_LATITUDE_REF)
                val parsedLat = parseRationalToDouble(savedLat, latRef == "S")
                Log.d("ExifRepo", "CHECK - Parsed latitude: $parsedLat")
            }

            // Копируем измененный файл в новое место
            context.contentResolver.openOutputStream(newUri)?.use { output ->
                tempFile.inputStream().use { input ->
                    input.copyTo(output)
                }
            }

            // Уведомляем систему об изменении
            context.contentResolver.notifyChange(newUri, null)

            navigateBackUri(newUri)

        } catch (e: Exception) {
            Log.e("ExifRepo", "Error saving tags", e)
        } finally {
            // Удаляем временный файл
            tempFile.delete()
        }
    }

    // Простой и правильный метод преобразования десятичных градусов в DMS
    private fun convertToRational(decimalDegrees: Double): String {
        val absDegrees = abs(decimalDegrees)
        val degrees = absDegrees.toInt()

        val minutesDouble = (absDegrees - degrees) * 60.0
        val minutes = minutesDouble.toInt()

        val seconds = (minutesDouble - minutes) * 60.0

        val secondsNumerator = (seconds * 100).toInt()

        return "$degrees/1,$minutes/1,$secondsNumerator/100"
    }

    private fun parseRationalToDouble(rationalString: String, isNegative: Boolean): Double {
        try {
            Log.d("ExifRepo", "Parsing rational: $rationalString, isNegative: $isNegative")

            // Пример: "55/1,45/1,2095/100"
            val parts = rationalString.split(",")
            if (parts.size != 3) {
                Log.e("ExifRepo", "Invalid format, expected 3 parts")
                return 0.0
            }

            // Парсим градусы
            val degreesPart = parts[0].split("/")
            if (degreesPart.size != 2) return 0.0
            val degrees = degreesPart[0].toDouble() / degreesPart[1].toDouble()

            // Парсим минуты
            val minutesPart = parts[1].split("/")
            if (minutesPart.size != 2) return 0.0
            val minutes = minutesPart[0].toDouble() / minutesPart[1].toDouble()

            // Парсим секунды
            val secondsPart = parts[2].split("/")
            if (secondsPart.size != 2) return 0.0
            val seconds = secondsPart[0].toDouble() / secondsPart[1].toDouble()

            Log.d("ExifRepo", "Parsed: degrees=$degrees, minutes=$minutes, seconds=$seconds")

            // Преобразуем в десятичные градусы
            val decimal = degrees + (minutes / 60.0) + (seconds / 3600.0)
            val result = if (isNegative) -decimal else decimal

            Log.d("ExifRepo", "Result: $result")
            return result

        } catch (e: Exception) {
            Log.e("ExifRepo", "Error parsing rational: $rationalString", e)
            return 0.0
        }
    }

    // Функция для форматирования координат с округлением
    private fun formatCoordinate(value: Double): String {
        return try {
            // Используем BigDecimal для точного округления
            val bd = BigDecimal.valueOf(value)
                .setScale(COORDINATE_DECIMALS, RoundingMode.HALF_UP)

            // Получаем строку и удаляем лишние нули в конце
            var result = bd.toPlainString()

            // Удаляем незначащие нули после точки
            if (result.contains('.')) {
                result = result.replace(Regex("0+$"), "")
                if (result.endsWith('.')) {
                    result = result.substring(0, result.length - 1)
                }
            }

            result
        } catch (e: Exception) {
            // Fallback на строковое форматирование
            val formatted = String.format("%.${COORDINATE_DECIMALS}f", value).replace(',', '.')
            formatted.replace(Regex("0+$"), "").replace(Regex("\\.$"), "")
        }
    }
}