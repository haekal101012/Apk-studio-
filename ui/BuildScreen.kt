// Isi BuildScreen
@Composable
fun BuildScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app; val p = app.projects.current
    var sign by remember { mutableStateOf(true) }; var keyId by remember { mutableStateOf<String?>(null) }; var pw by remember { mutableStateOf("") }
    val keys = app.keys.items; val sel = keys.firstOrNull { it.id == keyId } ?: keys.firstOrNull()
    val needPw = sign && sel?.kind == "P12"
    Screen("Build Center", onBack) {
        if (p == null) { item { Card2 { Text("Belum ada proyek aktif.") } }; return@Screen }
        item {
            Card2("Build: ${p.name}") {
                Text("Sumber: work.apk (hasil semua editor). Langkah: susun ulang ZIP (resources.arsc tanpa kompresi, selaras 4 byte) → tanda tangan v2 → verifikasi.", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Tanda tangani", Modifier.weight(1f)); Switch(sign, { sign = it }) }
                if (sign) {
                    if (keys.isEmpty()) Text("Belum ada key. Buat/impor di modul APK Signer.", color = MaterialTheme.colorScheme.error)
                    keys.forEach { k ->
                        Row(Modifier.fillMaxWidth().clickable { keyId = k.id }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = k.id == sel?.id, onClick = { keyId = k.id }); Column { Text(k.label); Text("${k.algo} · ${k.kind}", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    if (needPw) OutlinedTextField(pw, { pw = it }, Modifier.fillMaxWidth(), label = { Text("Kata sandi keystore") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                }
                Button(enabled = (!sign || sel != null) && (!needPw || pw.isNotEmpty()), onClick = {
                    val chosen = sel; val pass = pw.toCharArray(); val doSign = sign
                    app.op("Build ${p.name}") {
                        app.buildLog.clear()
                        val log = { s: String -> app.buildLog.add(s); Unit }
                        try {
                            val key = if (doSign) app.keys.load(chosen!!, pass) else null
                            val out = BuildPipeline.run(app, p, key, log)
                            app.history.add(BuildRecord(UUID.randomUUID().toString(), p.id, p.name, System.currentTimeMillis(), true, key != null,
                                chosen?.label.takeIf { doSign } ?: "-", out.absolutePath, out.length(), sha256(out), "OK"))
                            log("Selesai: ${out.name} (${out.length().mb()})")
                            "Build selesai: ${out.name}"
                        } catch (e: Throwable) {
                            log("GAGAL: ${e.message}")
                            app.history.add(BuildRecord(UUID.randomUUID().toString(), p.id, p.name, System.currentTimeMillis(), false, doSign,
                                chosen?.label ?: "-", "", 0, "", e.message ?: "error"))
                            throw e
                        }
                    }
                }) { Text("Mulai build") }
            }
        }
        item { Card2("Log build") { if (app.buildLog.isEmpty()) Text("Belum ada log.") else app.buildLog.forEach { Text(it, style = MaterialTheme.typography.bodySmall) } } }
    }
}
