package com.fastek.sdk

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

object FastekSDK {

    private const val API_URL = "https://fastek-api.tgldivin2.workers.dev/api/v1/sync"
    private const val MASTER_SDK_KEY = "kemisophie"
    
    private const val PREFS_NAME = "fastek_sdk_prefs"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LAST_ANNOUNCEMENT = "last_announcement_id"

    private val executor = Executors.newSingleThreadExecutor()

    @JvmStatic
    fun init(activity: Activity) {
        val context = activity.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId == null) {
            deviceId = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }

        val packageName = context.packageName
        val appName = try {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            packageName
        }

        var versionCode = 1
        var versionName = "1.0"
        try {
            val pInfo = context.packageManager.getPackageInfo(packageName, 0)
            versionName = pInfo.versionName ?: "1.0"
            versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }
        } catch (_: Exception) { }

        executor.execute {
            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("X-SDK-Key", MASTER_SDK_KEY)
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                }

                val payload = JSONObject().apply {
                    put("package_name", packageName)
                    put("app_name", appName)
                    put("device_id", deviceId)
                    put("version_code", versionCode)
                    put("version_name", versionName)
                    put("android_version", Build.VERSION.RELEASE)
                    put("device_model", "${Build.MANUFACTURER} ${Build.MODEL}")
                }

                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

                if (conn.responseCode == 200) {
                    val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(responseText)
                    if (json.optString("status") == "ok") {
                        handleServerResponse(activity, prefs, json)
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun handleServerResponse(
        activity: Activity,
        prefs: android.content.SharedPreferences,
        json: JSONObject
    ) {
        val updateObj = json.optJSONObject("update")
        val announcementObj = json.optJSONObject("announcement")

        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread

            if (updateObj != null && updateObj.optBoolean("available", false)) {
                val versionName = updateObj.optString("latest_version_name", "")
                val notes = updateObj.optString("release_notes", "")
                val downloadUrl = updateObj.optString("download_url", "")
                val forceUpdate = updateObj.optBoolean("force_update", false)

                val builder = AlertDialog.Builder(activity)
                    .setTitle("Mise à jour disponible ($versionName)")
                    .setMessage(notes.ifEmpty { "Une nouvelle version est disponible." })
                    .setCancelable(!forceUpdate)
                    .setPositiveButton("Mettre à jour") { _, _ ->
                        openUrl(activity, downloadUrl)
                        if (forceUpdate) activity.finish()
                    }

                if (!forceUpdate) {
                    builder.setNegativeButton("Plus tard", null)
                }
                builder.show()
                return@runOnUiThread
            }

            if (announcementObj != null) {
                val annId = announcementObj.optString("id", "")
                val annText = announcementObj.optString("text", "")
                val lastShownId = prefs.getString(KEY_LAST_ANNOUNCEMENT, "")

                if (annId.isNotEmpty() && annId != lastShownId && annText.isNotEmpty()) {
                    AlertDialog.Builder(activity)
                        .setTitle("Information FASTEK")
                        .setMessage(annText)
                        .setPositiveButton("Compris") { _, _ ->
                            prefs.edit().putString(KEY_LAST_ANNOUNCEMENT, annId).apply()
                        }
                        .show()
                }
            }
        }
    }

    private fun openUrl(context: Context, url: String) {
        if (url.isEmpty()) return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) { }
    }
}
