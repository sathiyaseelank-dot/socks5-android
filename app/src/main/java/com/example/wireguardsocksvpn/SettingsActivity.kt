package com.example.wireguardsocksvpn

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val etSocks = findViewById<EditText>(R.id.etSocksPort)
        val etWgPriv = findViewById<EditText>(R.id.etWgPrivate)
        val etWgListen = findViewById<EditText>(R.id.etWgListenPort)
        val etPeers = findViewById<EditText>(R.id.etPeers)
        val btnSave = findViewById<Button>(R.id.btnSave)

        etSocks.setText(if (Prefs.getSocksPort(this) > 0) Prefs.getSocksPort(this).toString() else "")
        etWgPriv.setText(Prefs.getWgPrivateKey(this))
        etWgListen.setText(Prefs.getWgListenPort(this).toString())
        etPeers.setText(Prefs.getWgPeersRaw(this))

        btnSave.setOnClickListener {
            val socksPort = etSocks.text.toString().toIntOrNull() ?: 0
            Prefs.setSocksPort(this, socksPort)
            Prefs.setWgPrivateKey(this, etWgPriv.text.toString().trim())
            Prefs.setWgListenPort(this, etWgListen.text.toString().toIntOrNull() ?: 51820)
            Prefs.setWgPeersRaw(this, etPeers.text.toString())
            finish()
        }
    }
}