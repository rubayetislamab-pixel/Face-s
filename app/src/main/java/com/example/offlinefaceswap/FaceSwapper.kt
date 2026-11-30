package com.example.offlinefaceswap

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import org.opencv.imgproc.Subdiv2D
import org.opencv.photo.Photo

class FaceSwapper(context: Context) {

    private val landmarker: FaceLandmarker

    init {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("face_landmarker.task")
            .build()

        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(1)
            .build()

        landmarker = FaceLandmarker.createFromOptions(context, options)
    }

    fun swapFaces(sourceBitmap: Bitmap, targetBitmap: Bitmap): Bitmap? {
        val srcPoints = detectLandmarks(sourceBitmap) ?: return null
        val dstPoints = detectLandmarks(targetBitmap) ?: return null

        val srcMat = Mat()
        val dstMat = Mat()
        Utils.bitmapToMat(sourceBitmap, srcMat)
        Utils.bitmapToMat(targetBitmap, dstMat)

        Imgproc.cvtColor(srcMat, srcMat, Imgproc.COLOR_RGBA2BGR)
        Imgproc.cvtColor(dstMat, dstMat, Imgproc.COLOR_RGBA2BGR)

        val warpedSrc = Mat.zeros(dstMat.size(), dstMat.type())

        val rect = Rect(0, 0, dstMat.cols(), dstMat.rows())
        val subdiv = Subdiv2D(rect)
        dstPoints.forEach { subdiv.insert(it) }

        val triangleList = MatOfFloat6()
        subdiv.getTriangleList(triangleList)
        val triangles = triangleList.toArray()

        for (i in triangles.indices step 6) {
            val pt1 = Point(triangles[i].toDouble(), triangles[i + 1].toDouble())
            val pt2 = Point(triangles[i + 2].toDouble(), triangles[i + 3].toDouble())
            val pt3 = Point(triangles[i + 4].toDouble(), triangles[i + 5].toDouble())

            val idx1 = findClosestPointIndex(pt1, dstPoints)
            val idx2 = findClosestPointIndex(pt2, dstPoints)
            val idx3 = findClosestPointIndex(pt3, dstPoints)

            if (idx1 != -1 && idx2 != -1 && idx3 != -1) {
                val srcTri = arrayOf(srcPoints[idx1], srcPoints[idx2], srcPoints[idx3])
                val dstTri = arrayOf(dstPoints[idx1], dstPoints[idx2], dstPoints[idx3])
                warpTriangle(srcMat, warpedSrc, srcTri, dstTri)
            }
        }

        val hullIndices = MatOfInt()
        val dstMatOfPoint = MatOfPoint(*dstPoints.toTypedArray())
        Imgproc.convexHull(dstMatOfPoint, hullIndices)

        val hullPoints = hullIndices.toArray().map { dstPoints[it] }.toTypedArray()
        val mask = Mat.zeros(dstMat.size(), CvType.CV_8UC1)
        Imgproc.fillConvexPoly(mask, MatOfPoint(*hullPoints), Scalar(255.0))

        val boundingRect = Imgproc.boundingRect(MatOfPoint(*hullPoints))
        val center = Point(
            boundingRect.x + boundingRect.width / 2.0,
            boundingRect.y + boundingRect.height / 2.0
        )

        val outputBgr = Mat()
        Photo.seamlessClone(warpedSrc, dstMat, mask, center, outputBgr, Photo.NORMAL_CLONE)

        Imgproc.cvtColor(outputBgr, outputBgr, Imgproc.COLOR_BGR2RGBA)
        val resultBitmap = Bitmap.createBitmap(outputBgr.cols(), outputBgr.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(outputBgr, resultBitmap)
        return resultBitmap
    }

    private fun detectLandmarks(bitmap: Bitmap): List<Point>? {
        val mpImage = BitmapImageBuilder(bitmap).build()
        val result = landmarker.detect(mpImage)
        val landmarks = result.faceLandmarks().firstOrNull() ?: return null

        return landmarks.map { landmark ->
            Point(
                (landmark.x() * bitmap.width).coerceIn(0f, (bitmap.width - 1).toFloat()).toDouble(),
                (landmark.y() * bitmap.height).coerceIn(0f, (bitmap.height - 1).toFloat()).toDouble()
            )
        }
    }

    private fun findClosestPointIndex(pt: Point, points: List<Point>): Int {
        return points.indexOfFirst { Math.hypot(it.x - pt.x, it.y - pt.y) < 1.5 }
    }

    private fun warpTriangle(src: Mat, dst: Mat, srcTri: Array<Point>, dstTri: Array<Point>) {
        val r1 = Imgproc.boundingRect(MatOfPoint(*srcTri))
        val r2 = Imgproc.boundingRect(MatOfPoint(*dstTri))

        if (r1.width <= 0 || r1.height <= 0 || r2.width <= 0 || r2.height <= 0) return

        val srcTriCropped = srcTri.map { Point(it.x - r1.x, it.y - r1.y) }.toTypedArray()
        val dstTriCropped = dstTri.map { Point(it.x - r2.x, it.y - r2.y) }.toTypedArray()

        val mask = Mat.zeros(r2.height, r2.width, CvType.CV_8UC1)
        Imgproc.fillConvexPoly(mask, MatOfPoint(*dstTriCropped), Scalar(255.0))

        val srcCrop = src.submat(r1)
        val warpMat = Imgproc.getAffineTransform(MatOfPoint2f(*srcTriCropped), MatOfPoint2f(*dstTriCropped))
        val dstCrop = Mat.zeros(r2.height, r2.width, src.type())

        Imgproc.warpAffine(srcCrop, dstCrop, warpMat, dstCrop.size(), Imgproc.INTER_LINEAR, Core.BORDER_REFLECT_101)
        dstCrop.copyTo(dst.submat(r2), mask)
    }
}
