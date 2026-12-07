// Bagian penting ResourceScreen (String Editor & File Manager)
@Composable
private fun StringsTab(app: ApkApp, p: Project, rev: Int) {
    val tbl by produceState<Result<Arsc.Table>?>(null, p.id, rev) { value = withContext(Dispatchers.IO) { runCatching { ArscTool.load(app, p.id) } } }
    var find by remember { mutableStateOf("") }; var rep by remember { mutableStateOf("") }
    var ic by remember { mutableStateOf(true) }; var edit by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val t = tbl?.getOrNull()
    Card2("String resources.arsc") {
        when {
            tbl == null -> Text("Membaca resources.arsc…")
            t == null -> Text(tbl?.exceptionOrNull()?.message ?: "resources.arsc tidak tersedia", color = MaterialTheme.colorScheme.error)
            else -> {
                Text("${t.pool.strings.size} string. Hanya nilai teks yang diedit; nama resource & berkas tidak disentuh.", style = MaterialTheme.typography.bodySmall)
                Field(find, { find = it }, "Cari teks"); Field(rep, { rep = it }, "Ganti dengan")
                Row(Modifier.clickable { ic = !ic }, verticalAlignment = Alignment.CenterVertically) { Checkbox(ic, { ic = it }); Text("Abaikan huruf besar/kecil") }
                val matches = if (find.isEmpty()) emptyList() else t.pool.strings.withIndex().filter { Arsc.editable(t, it.index) && it.value.contains(find, ic) }
                Button(enabled = find.isNotEmpty() && matches.isNotEmpty(), onClick = {
                    app.op("Mengganti string") {
                        val tb = ArscTool.load(app, p.id); val n = Arsc.replaceAll(tb, find, rep, ic)
                        if (n == 0) throw UserError("Tidak ada yang cocok"); ArscTool.save(app, p.id, tb); "$n string diganti"
                    }
                }) { Text("Ganti semua (${matches.size})") }
                matches.take(100).forEach { (i, s) -> Text(s.take(140), Modifier.fillMaxWidth().clickable { edit = i to s }.padding(vertical = 6.dp), style = MaterialTheme.typography.bodySmall) }
                if (find.isNotEmpty() && matches.isEmpty()) Text("Tidak ada hasil")
            }
        }
    }
}
