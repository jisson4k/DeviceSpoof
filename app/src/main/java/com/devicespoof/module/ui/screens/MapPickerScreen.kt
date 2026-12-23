    /**
     * 6.1.2: map diagnostics (size, land polygons drawn, land pixels in the canvas, JS errors) go to
     * Logcat tag "MirageMap". [landPx] is counted from the canvas bitmap, so it is proof even when a
     * screenshot cannot see a hardware-composited canvas.
     */
    @JavascriptInterface
    fun onStats(w: Int, h: Int, polys: Int, land: Int, errors: String, landPx: Int) {
        android.util.Log.i("MirageMap", "w=$w h=$h polys=$polys land=$land landpx=$landPx errors=[$errors]")
    }
