package com.supreme.g2sshopping

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.OutputStream
import java.lang.ref.WeakReference

class MainHook : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "G2SShopping"
        private const val TARGET_PKG = "com.google.android.googlequicksearchbox"
        private const val LENSIENT_ACTIVITY = "com.google.android.apps.search.lens.LensientActivity"
        private const val CAPSULE_BAR_TAG = "g2s_shopping_capsule_bar"
        private const val WATCHER_TAG_KEY = 0x5A3F1901

        @Volatile
        private var isLensientActive = false

        @Volatile
        private var currentLensientRef: WeakReference<Activity>? = null

        @Volatile
        private var screenWidth = 1440

        @Volatile
        private var screenHeight = 3120

        @Volatile
        private var latestRawCrop: Bitmap? = null

        @Volatile
        private var latestRawCropTime = 0L

        @Volatile
        private var latestCompressedCrop: Bitmap? = null

        @Volatile
        private var latestCompressedTime = 0L

        private val isSelfCompressing = ThreadLocal<Boolean>()
        private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != TARGET_PKG) return
        XposedBridge.log("$TAG: loaded in ${lpparam.processName}")
        hookBitmapCapture()
        hookLensientLifecycle()
    }

    private fun hookBitmapCapture() {
        try {
            // 1. Capture high-res crops from full-screen screenshot via Bitmap.createBitmap
            XposedHelpers.findAndHookMethod(
                Bitmap::class.java,
                "createBitmap",
                Bitmap::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Matrix::class.java,
                Boolean::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!isLensientActive) return
                        val src = param.args[0] as? Bitmap ?: return
                        val res = param.result as? Bitmap ?: return
                        if (res.isRecycled) return
                        val sw = src.width
                        val sh = src.height
                        val rw = res.width
                        val rh = res.height
                        // Must be cropping a smaller region out of a large screenshot/image
                        val srcIsLarge = sw >= screenWidth * 0.65f && sh >= screenHeight * 0.55f
                        val resIsReasonableCrop = rw >= 64 && rh >= 64 &&
                            !(rw >= sw * 0.94f && rh >= sh * 0.94f)
                        if (srcIsLarge && resIsReasonableCrop) {
                            try {
                                val copy = res.copy(Bitmap.Config.ARGB_8888, false)
                                if (copy != null) {
                                    latestRawCrop = copy
                                    latestRawCropTime = System.currentTimeMillis()
                                    Log.d(TAG, "Captured raw crop: ${rw}x${rh} from ${sw}x${sh}")
                                    triggerAttachAfterCrop()
                                }
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }
            )

            // 2. Capture compressed upload bitmap via Bitmap.compress (JPEG/WEBP)
            XposedHelpers.findAndHookMethod(
                Bitmap::class.java,
                "compress",
                Bitmap.CompressFormat::class.java,
                Int::class.javaPrimitiveType,
                OutputStream::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!isLensientActive) return
                        if (isSelfCompressing.get() == true) return
                        val bmp = param.thisObject as? Bitmap ?: return
                        if (bmp.isRecycled) return
                        val w = bmp.width
                        val h = bmp.height
                        val isFullScreen = w >= screenWidth * 0.92f && h >= screenHeight * 0.92f
                        if (w >= 80 && h >= 80 && !isFullScreen) {
                            try {
                                val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                                if (copy != null) {
                                    latestCompressedCrop = copy
                                    latestCompressedTime = System.currentTimeMillis()
                                    Log.d(TAG, "Captured compressed crop: ${w}x${h}")
                                }
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: hookBitmapCapture failed: ${t.message}")
        }
    }

    private fun hookLensientLifecycle() {
        try {
            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "onResume",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        if (activity.javaClass.name != LENSIENT_ACTIVITY) return
                        isLensientActive = true
                        currentLensientRef = WeakReference(activity)
                        val dm = activity.resources.displayMetrics
                        screenWidth = dm.widthPixels
                        screenHeight = dm.heightPixels
                        scheduleAttach(activity)
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "onPause",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        if (activity.javaClass.name != LENSIENT_ACTIVITY) return
                        isLensientActive = false
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                Activity::class.java,
                "onDestroy",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val activity = param.thisObject as? Activity ?: return
                        if (activity.javaClass.name != LENSIENT_ACTIVITY) return
                        isLensientActive = false
                        latestRawCrop = null
                        latestCompressedCrop = null
                    }
                }
            )
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: hookLensientLifecycle failed: ${t.message}")
        }
    }

    private fun triggerAttachAfterCrop() {
        val actRef = currentLensientRef ?: return
        for (delay in longArrayOf(120L, 450L)) {
            mainHandler.postDelayed({
                val act = actRef.get() ?: return@postDelayed
                if (!act.isFinishing && !act.isDestroyed) {
                    tryAttachCapsuleBar(act)
                }
            }, delay)
        }
    }

    private fun scheduleAttach(activity: Activity) {
        val actRef = WeakReference(activity)
        val decor = activity.window?.decorView
        if (decor != null && decor.getTag(WATCHER_TAG_KEY) != true) {
            decor.setTag(WATCHER_TAG_KEY, true)
            var attachedBarRef: WeakReference<View>? = null
            decor.viewTreeObserver.addOnGlobalLayoutListener {
                val act = actRef.get() ?: return@addOnGlobalLayoutListener
                if (act.isFinishing || act.isDestroyed) return@addOnGlobalLayoutListener
                val bar = attachedBarRef?.get()
                if (bar != null && bar.isAttachedToWindow) return@addOnGlobalLayoutListener
                val newlyAttached = tryAttachCapsuleBar(act)
                if (newlyAttached != null) {
                    attachedBarRef = WeakReference(newlyAttached)
                }
            }
        }
        // Also try immediately (e.g. when returning to an already-inflated results panel)
        mainHandler.post {
            val act = actRef.get() ?: return@post
            if (!act.isFinishing && !act.isDestroyed) {
                tryAttachCapsuleBar(act)
            }
        }
    }

    private fun tryAttachCapsuleBar(activity: Activity): View? {
        try {
            val decor = activity.window?.decorView ?: return null
            val res = activity.resources
            val pkg = activity.packageName

            val containerId = res.getIdentifier("lens_info_panel_container", "id", pkg)
            val panelId = res.getIdentifier("lens_info_panel", "id", pkg)
            val thumbId = res.getIdentifier("lensient_searchbox_thumbnail", "id", pkg)
            if (containerId == 0 || panelId == 0) return null

            val container = decor.findViewById<ViewGroup>(containerId) ?: return null
            val infoPanel = container.findViewById<View>(panelId) ?: return null

            val existing = container.findViewWithTag<HorizontalScrollView>(CAPSULE_BAR_TAG)
            if (existing != null) {
                populateCapsules(activity, existing, thumbId)
                return existing
            }

            val capsuleBar = HorizontalScrollView(activity).apply {
                tag = CAPSULE_BAR_TAG
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
                setPadding(dp(activity, 14f), dp(activity, 4f), dp(activity, 14f), dp(activity, 4f))
                visibility = View.GONE
                elevation = dp(activity, 10f).toFloat()
            }

            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            capsuleBar.addView(
                row,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )

            populateCapsules(activity, capsuleBar, thumbId)

            val lp = createTopLayoutParams(container)
            container.addView(capsuleBar, lp)

            val statusBarH = getStatusBarHeight(activity)
            val gapPx = dp(activity, 10f)
            val minBottomMarginPx = dp(activity, 120f)
            val fadeStartTop = statusBarH + dp(activity, 130f)
            val hideTop = statusBarH + dp(activity, 68f)

            val actRef = WeakReference(activity)
            val barRef = WeakReference(capsuleBar)
            val panelRef = WeakReference(infoPanel)
            val containerRef = WeakReference(container)

            container.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val act = actRef.get() ?: return true
                    val bar = barRef.get() ?: return true
                    val panel = panelRef.get() ?: return true
                    val cont = containerRef.get() ?: return true
                    if (act.isFinishing || act.isDestroyed) return true

                    val rowView = bar.getChildAt(0) as? LinearLayout
                    if (rowView == null || rowView.childCount == 0) {
                        if (bar.visibility != View.GONE) bar.visibility = View.GONE
                        return true
                    }

                    val panelTop = panel.top + panel.translationY
                    val panelOpen = panel.visibility == View.VISIBLE &&
                        cont.height > 0 &&
                        panelTop < cont.height - minBottomMarginPx

                    val thumbView = if (thumbId != 0) panel.findViewById<View>(thumbId) else null
                    val hasThumb = thumbView != null &&
                        thumbView.visibility == View.VISIBLE &&
                        thumbView.width > 0

                    if (panelOpen && hasThumb && panelTop > hideTop) {
                        if (bar.visibility != View.VISIBLE) {
                            bar.visibility = View.VISIBLE
                        }
                        val barH = if (bar.height > 0) bar.height else dp(act, 44f)
                        bar.translationY = (panelTop - barH - gapPx).coerceAtLeast(statusBarH.toFloat())

                        val alphaVal = if (panelTop < fadeStartTop) {
                            ((panelTop - hideTop) / (fadeStartTop - hideTop)).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                        bar.alpha = alphaVal
                    } else {
                        if (bar.visibility != View.GONE) {
                            bar.visibility = View.GONE
                        }
                    }
                    return true
                }
            })

            XposedBridge.log("$TAG: attached shopping capsule bar to LensientActivity")
            container.requestLayout()
            return capsuleBar
        } catch (t: Throwable) {
            Log.e(TAG, "tryAttachCapsuleBar failed", t)
            return null
        }
    }

    private fun populateCapsules(activity: Activity, capsuleBar: HorizontalScrollView, thumbId: Int) {
        val row = capsuleBar.getChildAt(0) as? LinearLayout ?: return
        val enabledKeys = ShoppingApps.queryEnabledKeys(activity)
        val apps = ShoppingApps.resolveAvailableApps(activity, enabledKeys)

        row.removeAllViews()
        if (apps.isEmpty()) return

        val night = isNightMode(activity)
        val pillBgColor = if (night) Color.parseColor("#E6202124") else Color.parseColor("#F5FFFFFF")
        val pillStrokeColor = if (night) Color.parseColor("#38FFFFFF") else Color.parseColor("#1F000000")
        val textColor = if (night) Color.parseColor("#FFF1F3F4") else Color.parseColor("#FF202124")

        apps.forEachIndexed { index, app ->
            val pill = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(dp(activity, 12f), dp(activity, 8f), dp(activity, 14f), dp(activity, 8f))
                background = GradientDrawable().apply {
                    setColor(pillBgColor)
                    cornerRadius = dp(activity, 20f).toFloat()
                    setStroke(dp(activity, 0.8f).coerceAtLeast(1), pillStrokeColor)
                }
                val ripple = TypedValue()
                if (activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
                    foreground = activity.getDrawable(ripple.resourceId)
                }
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(activity, 20f).toFloat())
                    }
                }
                setOnClickListener {
                    handleShoppingClick(activity, app, thumbId)
                }
            }

            if (app.icon != null) {
                val iconSize = dp(activity, 20f)
                val iconView = ImageView(activity).apply {
                    setImageDrawable(app.icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            outline.setOval(0, 0, view.width, view.height)
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                        marginEnd = dp(activity, 7f)
                    }
                }
                pill.addView(iconView)
            }

            val labelView = TextView(activity).apply {
                text = app.label
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
            }
            pill.addView(labelView)

            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (index < apps.lastIndex) {
                    marginEnd = dp(activity, 8f)
                }
            }
            row.addView(pill, lp)
        }
    }

    private fun handleShoppingClick(activity: Activity, app: ResolvedShoppingApp, thumbId: Int) {
        try {
            val bitmap = obtainBestCroppedBitmap(activity, thumbId)
            if (bitmap == null || bitmap.isRecycled) {
                Toast.makeText(activity, "未获取到圈选图片，请重新圈选", Toast.LENGTH_SHORT).show()
                return
            }

            val uri = ShoppingApps.CROP_IMAGE_URI
            isSelfCompressing.set(true)
            val saved = try {
                activity.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                } ?: false
            } finally {
                isSelfCompressing.set(false)
            }

            if (!saved) {
                Toast.makeText(activity, "保存裁剪图片失败", Toast.LENGTH_SHORT).show()
                return
            }

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("image", uri)
                setPackage(app.spec.packageName)
                if (!app.componentClass.isNullOrEmpty()) {
                    component = ComponentName(app.spec.packageName, app.componentClass)
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            try {
                activity.grantUriPermission(
                    app.spec.packageName,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }
            activity.startActivity(intent)
        } catch (t: Throwable) {
            Log.e(TAG, "handleShoppingClick failed for ${app.spec.packageName}", t)
            Toast.makeText(activity, "跳转 ${app.label} 失败: ${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun obtainBestCroppedBitmap(activity: Activity, thumbId: Int): Bitmap? {
        val raw = latestRawCrop?.takeIf { !it.isRecycled }
        val comp = latestCompressedCrop?.takeIf { !it.isRecycled }

        // Prefer whichever high-res capture is fresher (within 3 seconds, prefer raw over compressed)
        if (raw != null && comp != null) {
            return if (latestRawCropTime + 3000L >= latestCompressedTime) {
                Log.d(TAG, "Using raw crop ${raw.width}x${raw.height}")
                raw
            } else {
                Log.d(TAG, "Using compressed crop ${comp.width}x${comp.height}")
                comp
            }
        }
        if (raw != null) {
            Log.d(TAG, "Using raw crop ${raw.width}x${raw.height}")
            return raw
        }
        if (comp != null) {
            Log.d(TAG, "Using compressed crop ${comp.width}x${comp.height}")
            return comp
        }

        // Guaranteed fallback: extract directly from lensient_searchbox_thumbnail
        if (thumbId != 0) {
            val thumbView = activity.window?.decorView?.findViewById<ImageView>(thumbId)
            val drawable = thumbView?.drawable
            if (drawable != null) {
                val bmp = drawableToBitmap(drawable)
                if (bmp != null) {
                    Log.d(TAG, "Using thumbnail fallback ${bmp.width}x${bmp.height}")
                    return bmp
                }
            }
        }
        return null
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            return drawable.bitmap
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 256
        val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 256
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bmp
    }

    private fun createTopLayoutParams(parent: ViewGroup): ViewGroup.LayoutParams {
        return try {
            // Works for CoordinatorLayout.LayoutParams, FrameLayout.LayoutParams, etc.
            val lpClass = parent.javaClass.classLoader?.loadClass(
                "${parent.javaClass.name}\$LayoutParams"
            )
            if (lpClass != null && ViewGroup.LayoutParams::class.java.isAssignableFrom(lpClass)) {
                val lp = lpClass.getConstructor(
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ).newInstance(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ) as ViewGroup.LayoutParams
                try {
                    XposedHelpers.setIntField(lp, "gravity", Gravity.TOP)
                } catch (_: Throwable) {
                }
                lp
            } else {
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP
                )
            }
        } catch (_: Throwable) {
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun getStatusBarHeight(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else dp(context, 36f)
    }

    private fun isNightMode(ctx: Context): Boolean {
        val uiMode = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun dp(ctx: Context, v: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v,
            ctx.resources.displayMetrics
        ).toInt()
    }
}
