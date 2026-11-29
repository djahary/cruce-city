package com.mypk2.myapplication

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mypk2.myapplication.data.AdminAuth
import com.mypk2.myapplication.ui.CruceAdminApp
import com.mypk2.myapplication.ui.screens.LoginScreen
import com.mypk2.myapplication.ui.theme.CruceAdminTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            CruceAdminTheme {
                // null = comprobando la sesión guardada de Firebase Auth (spec 009, S2).
                var authed by remember { mutableStateOf<Boolean?>(null) }

                LaunchedEffect(Unit) { authed = AdminAuth.hasAdminSession() }

                // En debug, sin el marcador de emuladores, una franja roja fija dice «Conectado a PRODUCCIÓN»; en release no hace nada.
                FranjaProduccion {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        when (authed) {
                            null -> Unit
                            false -> LoginScreen(onLoginSuccess = { authed = true })
                            true -> CruceAdminApp(onLogout = {
                                AdminAuth.signOut()
                                authed = false
                            }, modifier = Modifier)
                        }
                    }
                }
            }
        }
    }
}
