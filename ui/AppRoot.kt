package com.apkstudio.pro.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

@Composable
fun AppRoot() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") { HomeScreen(onNavigate = { nav.navigate(it) }) }
        composable("manager") { ManagerScreen(onBack = { nav.popBackStack() }) }
        composable("identity") { IdentityScreen(onBack = { nav.popBackStack() }) }
        composable("icon") { IconScreen(onBack = { nav.popBackStack() }) }
        composable("manifest") { ManifestScreen(onBack = { nav.popBackStack() }) }
        composable("resource") { ResourceScreen(onBack = { nav.popBackStack() }) }
        composable("build") { BuildScreen(onBack = { nav.popBackStack() }) }
        composable("signer") { SignerScreen(onBack = { nav.popBackStack() }) }
        composable("export") { ExportScreen(onBack = { nav.popBackStack() }) }
    }
}

@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    val menus = listOf(
        "manager" to "APK Manager",
        "identity" to "Identity Editor",
        "icon" to "Icon Editor",
        "manifest" to "Manifest Editor",
        "resource" to "Resource Editor",
        "build" to "Build Center",
        "signer" to "APK Signer",
        "export" to "Export Center"
    )
    Screen("APK Studio Pro", null) {
        // Pake Row & chunked biar gak crash kayak LazyVerticalGrid di dalem LazyColumn
        items(menus.chunked(2).size) { rowIndex ->
            val row = menus.chunked(2)[rowIndex]
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (route, title) ->
                    Card(
                        onClick = { onNavigate(route) },
                        modifier = Modifier.weight(1f).aspectRatio(1f)
                    ) {
                        Box(
                            Modifier.fillMaxSize().padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleSmall,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                // Kalau item ganjil, kasih spacer biar sejajar
                if (row.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
