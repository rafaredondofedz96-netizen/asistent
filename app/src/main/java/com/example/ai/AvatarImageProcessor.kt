package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object AvatarImageProcessor {

    /**
     * Converts a chroma-key green (#00FF00) or uniform-background full-body avatar bitmap
     * into a tightly cropped transparent RGBA PNG saved in internal storage.
     */
    fun removeChromaKeyAndSavePng(context: Context, source: Bitmap): String {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Sample top-left corner in case background is solid dark/white instead of pure green
        val corner = pixels[0]
        val cr = Color.red(corner)
        val cg = Color.green(corner)
        val cb = Color.blue(corner)
        val isGreenScreen = cg > 130 && cg > cr + 45 && cg > cb + 45

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val px = pixels[idx]
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)

                val alpha = if (isGreenScreen) {
                    val greenExcess = g - max(r, b)
                    when {
                        greenExcess > 52 && g > 110 -> 0
                        greenExcess > 24 && g > 90 -> ((52 - greenExcess) * 255 / 28).coerceIn(0, 255)
                        else -> 255
                    }
                } else {
                    val dist = abs(r - cr) + abs(g - cg) + abs(b - cb)
                    when {
                        dist < 42 -> 0
                        dist < 80 -> ((dist - 42) * 255 / 38).coerceIn(0, 255)
                        else -> 255
                    }
                }

                // Despill green fringes on semi-transparent edges
                val cleanG = if (isGreenScreen && alpha in 1..254) {
                    min(g, max(r, b) + 10)
                } else {
                    g
                }

                pixels[idx] = Color.argb(alpha, r, cleanG, b)

                if (alpha > 20) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, w, 0, 0, w, h)

        val finalBitmap = if (maxX > minX && maxY > minY) {
            val pad = 12
            val cropX = (minX - pad).coerceAtLeast(0)
            val cropY = (minY - pad).coerceAtLeast(0)
            val cropW = (maxX - minX + 1 + pad * 2).coerceAtMost(w - cropX)
            val cropH = (maxY - minY + 1 + pad * 2).coerceAtMost(h - cropY)
            Bitmap.createBitmap(outBitmap, cropX, cropY, cropW, cropH)
        } else {
            outBitmap
        }

        val outFile = File(context.filesDir, "avatar_sprite_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        return outFile.absolutePath
    }
}
