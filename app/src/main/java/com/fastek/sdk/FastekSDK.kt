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
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.widget.ProgressBar
import android.widget.Toast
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
        builder.setPositiveButton("Mettre a jour") { _, _ -> Installer.start(activity, url) }
        if (!forced) builder.setNegativeButton("Plus tard", null)
        val dialog = builder.create()
        dialog.setCancelable(!forced)
        dialog.setCanceledOnTouchOutside(!forced)
        dialog.show()
    }

    /**
     * Téléchargement et installation de la mise à jour sans quitter l'application.
     * Android impose toujours l'accord de l'utilisateur (un appui sur « Installer ») ; seul le téléchargement
     * est automatique. Une mise à jour signée avec une autre clé que l'application installée est refusée par le système.
     */
    private object Installer {
        private const val ACTION = "com.fastek.sdk.INSTALL_STATUS"
        private var receiver: BroadcastReceiver? = null

        fun start(activity: Activity, url: String) {
            if (!url.startsWith("https://")) {
                FastekSDK.openUrl(activity, url)
                return
            }
            if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
                AlertDialog.Builder(activity)
                    .setTitle("Autorisation nécessaire")
                    .setMessage(
                        "Pour installer la mise à jour directement, autorise l'application à installer des applications, " +
                            "puis reviens et relance la mise à jour."
                    )
                    .setPositiveButton("Autoriser") { _, _ ->
                        activity.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
                        )
                    }
                    .setNegativeButton("Annuler", null)
                    .show()
                return
            }

            val barre = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
            barre.isIndeterminate = true
            barre.max = 100
            barre.setPadding(48, 32, 48, 8)
            val fenetre = AlertDialog.Builder(activity)
                .setTitle("Téléchargement de la mise à jour")
                .setView(barre)
                .setCancelable(false)
                .create()
            fenetre.show()

            val ctx = activity.applicationContext
            FastekSDK.executor.execute {
                try {
                    telechargerEtInstaller(ctx, url) { pourcent ->
                        activity.runOnUiThread {
                            barre.isIndeterminate = false
                            barre.progress = pourcent
                        }
                    }
                    activity.runOnUiThread { if (fenetre.isShowing) fenetre.dismiss() }
                } catch (e: Exception) {
                    Log.w(FastekSDK.TAG, "Mise à jour impossible : " + (e.message ?: ""))
                    activity.runOnUiThread {
                        if (fenetre.isShowing) fenetre.dismiss()
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            AlertDialog.Builder(activity)
                                .setTitle("Téléchargement impossible")
                                .setMessage("Vérifie ta connexion internet, puis réessaie. Tu peux aussi télécharger la mise à jour depuis le site.")
                                .setPositiveButton("Ouvrir le site") { _, _ -> FastekSDK.openUrl(activity, url) }
                                .setNegativeButton("Fermer", null)
                                .show()
                        }
                    }
                }
            }
        }

        private fun telechargerEtInstaller(ctx: Context, url: String, progression: (Int) -> Unit) {
            val installateur = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(ctx.packageName)
            // Android 12 et plus : une mise à jour peut s'installer sans confirmation quand c'est cette application
            // qui a installé la version précédente.
            if (Build.VERSION.SDK_INT >= 31) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val idSession = installateur.createSession(params)
            val session = installateur.openSession(idSession)
            var conn: HttpURLConnection? = null
            try {
                conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 20000
                conn.readTimeout = 30000
                if (conn.responseCode != 200) throw IllegalStateException("HTTP " + conn.responseCode)
                val total = conn.contentLengthLong
                session.openWrite("package", 0, if (total > 0) total else -1).use { sortie ->
                    conn.inputStream.use { entree ->
                        val tampon = ByteArray(64 * 1024)
                        var lus = 0L
                        var dernier = -1
                        while (true) {
                            val n = entree.read(tampon)
                            if (n < 0) break
                            sortie.write(tampon, 0, n)
                            lus += n
                            if (total > 0) {
                                val pct = (lus * 100 / total).toInt()
                                if (pct != dernier) {
                                    dernier = pct
                                    progression(pct)
                                }
                            }
                        }
                        sortie.flush()
                        session.fsync(sortie)
                    }
                }
                surveillerInstallation(ctx)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val retour = PendingIntent.getBroadcast(ctx, idSession, Intent(ACTION).setPackage(ctx.packageName), flags)
                session.commit(retour.intentSender)
            } catch (e: Exception) {
                session.abandon()
                throw e
            } finally {
                conn?.disconnect()
                session.close()
            }
        }

        /** Reçoit l'avancement de l'installation : ouvre la confirmation du système, ou signale un échec. */
        private fun surveillerInstallation(ctx: Context) {
            receiver?.let {
                try {
                    ctx.unregisterReceiver(it)
                } catch (e: Exception) {
                    // déjà retiré
                }
            }
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    val statut = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                    if (statut == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        val confirmation: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                            i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            i.getParcelableExtra(Intent.EXTRA_INTENT)
                        }
                        if (confirmation != null) {
                            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            c.startActivity(confirmation)
                        }
                        return
                    }
                    if (statut != PackageInstaller.STATUS_SUCCESS) {
                        val detail = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                        Toast.makeText(c, "Installation non terminée. " + detail, Toast.LENGTH_LONG).show()
                    }
                    try {
                        c.unregisterReceiver(this)
                    } catch (e: Exception) {
                        // déjà retiré
                    }
                    receiver = null
                }
            }
            val filtre = IntentFilter(ACTION)
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(r, filtre, Context.RECEIVER_NOT_EXPORTED)
            else ctx.registerReceiver(r, filtre)
            receiver = r
        }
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
