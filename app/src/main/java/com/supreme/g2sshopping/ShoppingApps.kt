package com.supreme.g2sshopping

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import android.net.Uri

data class ShoppingAppSpec(
    val key: String,
    val packageName: String,
    val fallbackLabel: String,
    val defaultEnabled: Boolean = true
)

data class ResolvedShoppingApp(
    val spec: ShoppingAppSpec,
    val label: String,
    val icon: Drawable?,
    val componentClass: String?
)

object ShoppingApps {
    const val PROVIDER_AUTHORITY = "com.supreme.g2sshopping.imageprovider"
    val CROP_IMAGE_URI: Uri = Uri.parse("content://$PROVIDER_AUTHORITY/crop.jpg")
    val CONFIG_URI: Uri = Uri.parse("content://$PROVIDER_AUTHORITY/config")

    val ALL: List<ShoppingAppSpec> = listOf(
        ShoppingAppSpec(
            key = "PDD_SHOPPING",
            packageName = "com.xunmeng.pinduoduo",
            fallbackLabel = "图片搜低价",
            defaultEnabled = true
        ),
        ShoppingAppSpec(
            key = "TAO_BAO_SHOPPING",
            packageName = "com.taobao.taobao",
            fallbackLabel = "拍立淘",
            defaultEnabled = true
        ),
        ShoppingAppSpec(
            key = "JD_SHOPPING",
            packageName = "com.jingdong.app.mall",
            fallbackLabel = "拍照购",
            defaultEnabled = true
        ),
        ShoppingAppSpec(
            key = "XIANYU_SHOPPING",
            packageName = "com.taobao.idlefish",
            fallbackLabel = "闲鱼搜索",
            defaultEnabled = true
        ),
        ShoppingAppSpec(
            key = "DEWU_SHOPPING",
            packageName = "com.shizhuang.duapp",
            fallbackLabel = "得物识图",
            defaultEnabled = true
        ),
        ShoppingAppSpec(
            key = "VIP_SHOPPING",
            packageName = "com.achievo.vipshop",
            fallbackLabel = "唯品会",
            defaultEnabled = true
        )
    )

    fun queryEnabledKeys(context: Context): Set<String> {
        val fallback = ALL.filter { it.defaultEnabled }.map { it.key }.toSet()
        return try {
            context.contentResolver.query(CONFIG_URI, null, null, null, null)?.use { cursor ->
                val result = LinkedHashSet<String>()
                val keyIdx = cursor.getColumnIndex("key")
                val enabledIdx = cursor.getColumnIndex("enabled")
                while (cursor.moveToNext()) {
                    val key = if (keyIdx >= 0) cursor.getString(keyIdx) else continue
                    val enabled = if (enabledIdx >= 0) cursor.getInt(enabledIdx) == 1 else true
                    if (enabled) result.add(key)
                }
                if (cursor.count > 0) result else fallback
            } ?: fallback
        } catch (_: Throwable) {
            fallback
        }
    }

    fun resolveAvailableApps(context: Context, enabledKeys: Set<String>): List<ResolvedShoppingApp> {
        val pm = context.packageManager
        val list = ArrayList<ResolvedShoppingApp>()
        for (spec in ALL) {
            if (spec.key !in enabledKeys) continue
            val resolved = resolveSingleApp(pm, spec) ?: continue
            list.add(resolved)
        }
        return list
    }

    fun resolveSingleApp(pm: PackageManager, spec: ShoppingAppSpec): ResolvedShoppingApp? {
        return try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                setPackage(spec.packageName)
            }
            val matches: List<ResolveInfo> = pm.queryIntentActivities(sendIntent, PackageManager.MATCH_DEFAULT_ONLY)
            val info = matches.firstOrNull() ?: return null

            val label = info.loadLabel(pm)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: spec.fallbackLabel
            val icon = try {
                info.loadIcon(pm) ?: pm.getApplicationIcon(spec.packageName)
            } catch (_: Throwable) {
                try {
                    pm.getApplicationIcon(spec.packageName)
                } catch (_: Throwable) {
                    null
                }
            }
            ResolvedShoppingApp(
                spec = spec,
                label = label,
                icon = icon,
                componentClass = info.activityInfo?.name
            )
        } catch (_: Throwable) {
            null
        }
    }
}
