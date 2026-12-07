package com.apkstudio.pro.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
    Screen("APK Studio Pro", null) {
        item {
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
            LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.heightIn(max = 500.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(menus.size) { i ->
                    val (route, title) = menus[i]
                    Card(onClick = { onNavigate(route) }, modifier = Modifier.aspectRatio(1f)) {
                        Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Text(title, style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
