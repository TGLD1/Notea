/*
 * ============================================================================
 *  FASTEK SDK - Android            Fichier : FastekSDK.kt
 * ============================================================================
 *
 *  MODE D'EMPLOI
 *  -------------
 *
 *  1. Copier ce fichier dans votre projet :
 *         app/src/main/java/com/fastek/sdk/FastekSDK.kt
 *
 *  2. Declarer la permission Internet dans AndroidManifest.xml :
 *         <uses-permission android:name="android.permission.INTERNET" />
 *
 *  3. Initialiser le SDK dans votre Activity principale (onCreate) :
 *         FastekSDK.init(this, "VOTRE_CLE_SDK")
 *         FastekSDK.check(this)
 *
 *  4. Pour tester le canal beta :
 *         FastekSDK.init(this, "VOTRE_CLE_SDK", null, "beta")
 *
 *  5. Pour les notifications push (optionnel, Firebase requis) :
 *         FastekSDK.registerPushToken(this, FirebaseMessaging.getInstance().token.result)
 *
 *  CE QUE LE SDK ENVOIE AUTOMATIQUEMENT
 *  ------------------------------------
 *      - le nom du package, le nom de l'application
 *      - l'identifiant unique de l'appareil (ANDROID_ID)
 *      - le versionCode et le versionName installes
 *      - la version d'Android, l'API level et le modele
 *      - le canal (production ou beta)
 *
 *  CE QUE LE SDK AFFICHE SANS CODE SUPPLEMENTAIRE
 *  ----------------------------------------------
 *      - la boite de mise a jour (bloquante si force_update)
 *      - les annonces diffusees depuis le tableau de bord
 *      - l'ecran de maintenance (bloquant)
 *      - un message si l'application est rejetee
 *
 *  Aucune dependance externe : uniquement les API Android standard.
 * ============================================================================
 */

package com.fastek.sdk

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object FastekSDK {

    private const val TAG = "FastekSDK"
    private const val PREFS = "fastek_sdk_prefs"
    private const val KEY_SEEN_ANNOUNCEMENT = "seen_announcement_id"
    private const val DEFAULT_ENDPOINT = "https://fastek-api.tgldivin2.workers.dev/api/v1/sync"

    private var sdkKey: String = ""
    private var endpoint: String = DEFAULT_ENDPOINT
    private var channel: String = "production"
    private var appContext: Context? = null
    private val executor = Executors.newSingleThreadExecutor()

    data class Result(val success: Boolean, val message: String, val data: JSONObject?)

    fun init(context: Context, key: String, customEndpoint: String? = null, customChannel: String? = null) {
        appContext = context.applicationContext
        sdkKey = key.trim()
        if (!customEndpoint.isNullOrBlank()) endpoint = customEndpoint.trim()
        if (!customChannel.isNullOrBlank()) channel = customChannel.trim()
    }

    fun check(activity: Activity, onResult: ((Result) -> Unit)? = null) {
        val ctx = appContext ?: activity.applicationContext
        if (sdkKey.isEmpty()) {
            Log.w(TAG, "SDK non initialise : appelez FastekSDK.init() avant check().")
            return
        }
        executor.execute {
            val result = performCheck(ctx)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                onResult?.invoke(result)
                if (result.success) handleResponse(activity, result.data)
                else Log.w(TAG, "Verification impossible : " + result.message)
            }
        }
    }

    fun registerPushToken(context: Context, token: String) {
        val ctx = appContext ?: context.applicationContext
        if (sdkKey.isEmpty() || token.isEmpty()) return
        executor.execute {
            var conn: HttpURLConnection? = null
            try {
                val payload = JSONObject()
                payload.put("token", token)
                payload.put("package_name", ctx.packageName)
                payload.put("device_id", deviceId(ctx))
                payload.put("platform", "android")
                conn = URL(endpoint.replace("/sync", "/push/register")).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("X-SDK-Key", sdkKey)
                val out = conn.outputStream
                out.write(payload.toString().toByteArray(Charsets.UTF_8))
                out.flush()
                out.close()
                conn.responseCode
            } catch (e: Exception) {
                Log.w(TAG, "Enregistrement push impossible : " + (e.message ?: ""))
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun performCheck(ctx: Context): Result {
        var conn: HttpURLConnection? = null
        try {
            val payload = JSONObject()
            payload.put("package_name", ctx.packageName)
            payload.put("app_name", appName(ctx))
            payload.put("device_id", deviceId(ctx))
            payload.put("version_code", versionCode(ctx))
            payload.put("version_name", versionName(ctx))
            payload.put("android_version", Build.VERSION.RELEASE ?: "")
            payload.put("device_model", Build.MODEL ?: "")
            payload.put("sdk_int", Build.VERSION.SDK_INT)
            payload.put("channel", channel)

            conn = URL(endpoint).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("X-SDK-Key", sdkKey)

            val out = conn.outputStream
            out.write(payload.toString().toByteArray(Charsets.UTF_8))
            out.flush()
            out.close()

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) return Result(false, "HTTP " + code + " : " + body, null)
            return Result(true, "ok", JSONObject(body))
        } catch (e: Exception) {
            return Result(false, e.message ?: "erreur reseau", null)
        } finally {
            conn?.disconnect()
        }
    }

    private fun handleResponse(activity: Activity, data: JSONObject?) {
        if (data == null) return
        when (data.optString("status", "")) {
            "pending" -> Log.i(TAG, "Application en attente de validation par l'administrateur.")
            "rejected" -> showInfo(activity, "Application non autorisee", "Cette application a ete rejetee par l'administrateur.")
            "ok" -> {
                val maint = data.optJSONObject("maintenance")
                if (maint != null && maint.optBoolean("enabled", false)) {
                    showMaintenance(activity, maint.optString("message", "Service en maintenance."))
                    return
                }
                showAnnouncement(activity, data.optJSONObject("announcement"))
                showUpdate(activity, data.optJSONObject("update"))
            }
        }
    }

    private fun showMaintenance(activity: Activity, message: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        val builder = AlertDialog.Builder(activity)
        builder.setTitle("Maintenance en cours")
        builder.setMessage(message)
        builder.setPositiveButton("Fermer") { _, _ -> }
        val dialog = builder.create()
        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
    }

    private fun showUpdate(activity: Activity, update: JSONObject?) {
        if (update == null) return
        if (!update.optBoolean("available", false)) return
        val url = update.optString("download_url", "")
        if (url.isEmpty()) return
        val versionName = update.optString("latest_version_name", "")
        val notes = update.optString("release_notes", "")
        val forced = update.optBoolean("force_update", false)

        val message = StringBuilder()
        if (versionName.isNotEmpty()) message.append("Nouvelle version : ").append(versionName).append(" - ")
        message.append(notes)

        val builder = AlertDialog.Builder(activity)
        builder.setTitle("Mise a jour disponible")
        builder.setMessage(message.toString())
        builder.setPositiveButton("Mettre a jour") { _, _ -> openUrl(activity, url) }
        if (!forced) builder.setNegativeButton("Plus tard", null)
        val dialog = builder.create()
        dialog.setCancelable(!forced)
        dialog.setCanceledOnTouchOutside(!forced)
        dialog.show()
    }

    private fun showAnnouncement(activity: Activity, announcement: JSONObject?) {
        if (announcement == null) return
        val id = announcement.optString("id", "")
        val text = announcement.optString("text", "")
        if (id.isEmpty() || text.isEmpty()) return
        val ctx = activity.applicationContext
        if (seenAnnouncement(ctx) == id) return
        markAnnouncementSeen(ctx, id)
        showInfo(activity, "Information", text)
    }

    private fun showInfo(activity: Activity, title: String, message: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    private fun openUrl(activity: Activity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Log.w(TAG, "Impossible d'ouvrir le lien : " + url)
        }
    }

    private fun deviceId(ctx: Context): String {
        val androidId = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
        return if (androidId.isNullOrEmpty()) "unknown-device" else androidId
    }

    private fun appName(ctx: Context): String {
        return try {
            ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
        } catch (e: Exception) {
            ctx.packageName
        }
    }

    private fun versionCode(ctx: Context): Int {
        return try {
            val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
            else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        } catch (e: Exception) {
            0
        }
    }

    private fun versionName(ctx: Context): String {
        return try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }

    private fun seenAnnouncement(ctx: Context): String {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SEEN_ANNOUNCEMENT, "") ?: ""
    }

    private fun markAnnouncementSeen(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SEEN_ANNOUNCEMENT, id).apply()
    }
}
