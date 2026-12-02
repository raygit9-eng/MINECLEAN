package com.mineclean

import android.app.Application
import android.util.Log
import org.opencv.android.OpenCVLoader

class MineCleanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (!OpenCVLoader.initLocal()) Log.e("MineClean", "OpenCV failed to initialise")
    }
}
