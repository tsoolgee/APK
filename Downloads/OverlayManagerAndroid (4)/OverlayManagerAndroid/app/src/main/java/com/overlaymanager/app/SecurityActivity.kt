package com.overlaymanager.app

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

/**
 * One screen for every "protect the device / protect this app" option:
 * owner stamp shown on the lock screen, changing the app PIN, the
 * device-admin anti-theft deterrent (see AppDeviceAdminReceiver for its real
 * limits), and exempting the app from battery optimization so the overlay
 * service survives being swiped away from Recents.
 */
class SecurityActivity : Activity() {

    private lateinit var dpm: DevicePolicyManager
    private lateinit var adminComponent: ComponentName
    private lateinit var adminStatusView: TextView
    private lateinit var toggleAdminButton: Button

    companion object {
        private const val REQUEST_ENABLE_ADMIN = 3001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_security)
        title = getString(R.string.security_title)

        dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        adminComponent = ComponentName(this, AppDeviceAdminReceiver::class.java)

        val prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)

        val nameField = findViewById<EditText>(R.id.fieldOwnerName)
        val phoneField = findViewById<EditText>(R.id.fieldOwnerPhone)
        nameField.setText(prefs.getString(Prefs.KEY_OWNER_NAME, ""))
        phoneField.setText(prefs.getString(Prefs.KEY_OWNER_PHONE, ""))

        findViewById<Button>(R.id.buttonSaveOwnerInfo).setOnClickListener {
            prefs.edit()
                .putString(Prefs.KEY_OWNER_NAME, nameField.text.toString().trim())
                .putString(Prefs.KEY_OWNER_PHONE, phoneField.text.toString().trim())
                .apply()
            Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.buttonChangePin).setOnClickListener {
            startActivity(Intent(this, LockActivity::class.java).putExtra(LockActivity.EXTRA_FORCE_SETUP, true))
        }

        adminStatusView = findViewById(R.id.textAdminStatus)
        toggleAdminButton = findViewById(R.id.buttonToggleAdmin)
        toggleAdminButton.setOnClickListener { toggleAdmin() }
        refreshAdminStatus()

        findViewById<Button>(R.id.buttonBatteryExemption).setOnClickListener {
            requestBatteryExemption()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAdminStatus()
    }

    private fun refreshAdminStatus() {
        val active = dpm.isAdminActive(adminComponent)
        adminStatusView.setText(if (active) R.string.admin_status_on else R.string.admin_status_off)
        toggleAdminButton.setText(if (active) R.string.disable_admin else R.string.enable_admin)
    }

    private fun toggleAdmin() {
        if (dpm.isAdminActive(adminComponent)) {
            dpm.removeActiveAdmin(adminComponent)
            refreshAdminStatus()
            Toast.makeText(this, R.string.admin_disabled_toast, Toast.LENGTH_SHORT).show()
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_add_explanation))
            }
            try {
                startActivityForResult(intent, REQUEST_ENABLE_ADMIN)
            } catch (e: android.content.ActivityNotFoundException) {
                Toast.makeText(this, R.string.admin_not_supported, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ENABLE_ADMIN) {
            refreshAdminStatus()
        }
    }

    /**
     * Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS only exists on
     * API 23+; before that, Android doesn't kill foreground-service apps
     * for battery reasons in the first place, so there is nothing to ask for.
     */
    private fun requestBatteryExemption() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, R.string.battery_exemption_not_needed, Toast.LENGTH_SHORT).show()
            return
        }
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, R.string.battery_exemption_already_granted, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        try {
            startActivity(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            // Some OEM ROMs (mainly Xiaomi/Huawei) hide this screen and require
            // going through their own custom battery-manager app instead -
            // nothing more we can do generically here.
            Toast.makeText(this, R.string.battery_exemption_unavailable, Toast.LENGTH_LONG).show()
        }
    }
}
