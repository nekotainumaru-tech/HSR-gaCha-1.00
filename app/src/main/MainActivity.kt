@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.hsrgacha

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// ---------- データ ----------
data class Led(val id: String, val d: String, val note: String, val j: Int, val p: Int, val s: Int)
data class Pull(val id: String, val d: String, val b: String, val c: Int, val name: String, val pos: Int, val lost: Boolean, val imp: Boolean)
data class Chr(val id: String, val name: String, val e: Int, val lc: Int, val lcName: String = "")
data class Pity(val n: Int = 0, val g: Boolean = false)

val BANNERS = listOf("char" to "限定キャラ", "lc" to "限定光円錐", "std" to "通常")
val MAXP = mapOf("char" to 90, "lc" to 80, "std" to 90)

fun uid(): String = UUID.randomUUID().toString().take(8)
fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
fun emptyPity(): Map<String, Pity> = mapOf("char" to Pity(), "lc" to Pity(), "std" to Pity())
fun JSONArray.objs(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

fun applyP(m: Map<String, Pity>, l: Pull): Map<String, Pity> {
    val p = m[l.b] ?: Pity()
    val np = if (l.name.isNotEmpty() && l.pos in 1..l.c) Pity(l.c - l.pos, l.lost && l.b != "std") else Pity(p.n + l.c, p.g)
    return m + (l.b to np)
}

class Store(private val sp: SharedPreferences, private val ctx: Context? = null) {
    val ledger = mutableStateListOf<Led>()
    val pulls = mutableStateListOf<Pull>()
    val roster = mutableStateListOf<Chr>()
    val raw = LinkedHashMap<String, JSONObject>()
    var pity by mutableStateOf(emptyPity())

    init { load() }

    private fun load() {
        val t = sp.getString("data", null) ?: return
        try {
            val o = JSONObject(t)
            o.optJSONArray("snaps")?.objs()?.forEach { ledger.add(Led(it.getString("id"), it.getString("d"), it.getString("note"), it.getInt("j"), it.getInt("p"), it.getInt("s"))) }
            o.optJSONArray("pulls")?.objs()?.forEach { pulls.add(Pull(it.getString("id"), it.getString("d"), it.getString("b"), it.getInt("c"), it.getString("name"), it.getInt("pos"), it.getBoolean("lost"), it.getBoolean("imp"))) }
            o.optJSONArray("roster")?.objs()?.forEach { roster.add(Chr(it.getString("id"), it.getString("name"), it.getInt("e"), it.getInt("lc"), it.optString("lcn"))) }
            o.optJSONObject("raw")?.let { r -> r.keys().forEach { k -> raw[k] = r.getJSONObject(k) } }
            val pj = o.optJSONObject("pity")
            if (pj != null) {
                pity = emptyPity().mapValues { (k, v) -> pj.optJSONObject(k)?.let { Pity(it.getInt("n"), it.getBoolean("g")) } ?: v }
            } else rebuild()
        } catch (e: Exception) {
        }
    }

    fun save() {
        val o = JSONObject()
        o.put("snaps", JSONArray().apply { ledger.forEach { put(JSONObject().put("id", it.id).put("d", it.d).put("note", it.note).put("j", it.j).put("p", it.p).put("s", it.s)) } })
        o.put("pulls", JSONArray().apply { pulls.forEach { put(JSONObject().put("id", it.id).put("d", it.d).put("b", it.b).put("c", it.c).put("name", it.name).put("pos", it.pos).put("lost", it.lost).put("imp", it.imp)) } })
        o.put("roster", JSONArray().apply { roster.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("e", it.e).put("lc", it.lc).put("lcn", it.lcName)) } })
        o.put("raw", JSONObject().apply { raw.forEach { (k, v) -> put(k, v) } })
        o.put("pity", JSONObject().apply { pity.forEach { (k, v) -> put(k, JSONObject().put("n", v.n).put("g", v.g)) } })
        sp.edit().putString("data", o.toString()).apply()
        ctx?.let { HsrWidget.refresh(it) }
    }

    /** 履歴から★5光円錐の所持数(同名の枚数)を集計する */
    fun lcCounts(): Map<String, Int> {
        val m = mutableMapOf<String, Int>()
        raw.values.forEach { v ->
            if (v.optInt("k") == 5 && v.optString("i").length == 5) {
                val n = v.optString("n").ifEmpty { "ID" + v.optString("i") }
                m[n] = (m[n] ?: 0) + 1
            }
        }
        pulls.forEach { l -> if (!l.imp && l.b == "lc" && l.name.isNotEmpty()) m[l.name] = (m[l.name] ?: 0) + 1 }
        return m
    }

    /** 履歴にある名前から、アイテムID(キャラ4桁/光円錐5桁)を引く */
    fun nameIds(): Map<String, String> {
        val m = HashMap<String, String>()
        raw.values.forEach { v ->
            val n = v.optString("n")
            val i = v.optString("i")
            if (n.isNotEmpty() && i.isNotEmpty()) m[n] = i
        }
        return m
    }

    fun rebuild() {
        var m = emptyPity()
        pulls.forEach { m = applyP(m, it) }
        pity = m
    }

    fun addPull(l: Pull) {
        pulls.add(l)
        pity = applyP(pity, l)
        if (l.b == "char" && l.name.isNotEmpty()) {
            val i = roster.indexOfFirst { it.name == l.name }
            if (i >= 0) roster[i] = roster[i].copy(e = minOf(6, roster[i].e + 1)) else roster.add(Chr(uid(), l.name, 0, 0))
        }
        save()
    }

    /** 跳躍履歴のリンク(認証キーつき)から、履歴を公式サーバーより取得して取り込む */
    fun fetchFromLink(text: String, onProgress: (String) -> Unit, onDone: (String) -> Unit) {
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            try {
                val items = fetchAll(text) { m -> h.post { onProgress(m) } }
                h.post { onDone(ingest(items)) }
            } catch (e: Exception) {
                h.post { onDone(e.message ?: "取得に失敗しました") }
            }
        }.start()
    }

    private fun fetchAll(text: String, progress: (String) -> Unit): List<JSONObject> {
        val m = Regex("""https?://\S+""").find(text.trim()) ?: throw Exception("リンクが見つかりません")
        val uri = android.net.Uri.parse(m.value)
        if (uri.getQueryParameter("authkey") == null) throw Exception("リンクに認証キー(authkey)が含まれていません")
        val cn = (uri.host ?: "").contains("mihoyo.com")
        val base = if (cn) "https://public-operation-hkrpg.mihoyo.com/common/gacha_record/api/getGachaLog"
        else "https://public-operation-hkrpg-sg.hoyoverse.com/common/gacha_record/api/getGachaLog"
        val skip = setOf("gacha_type", "default_gacha_type", "page", "size", "end_id")
        val out = mutableListOf<JSONObject>()
        for ((t, label) in listOf("11" to "限定キャラ", "12" to "限定光円錐", "1" to "通常")) {
            var endId = "0"
            var page = 1
            while (true) {
                val b = android.net.Uri.parse(base).buildUpon()
                for (n in uri.queryParameterNames) {
                    if (n in skip) continue
                    b.appendQueryParameter(n, uri.getQueryParameter(n) ?: "")
                }
                b.appendQueryParameter("gacha_type", t).appendQueryParameter("default_gacha_type", t)
                    .appendQueryParameter("page", page.toString()).appendQueryParameter("size", "20")
                    .appendQueryParameter("end_id", endId)
                val json = httpGet(b.build().toString())
                val list = json.optJSONObject("data")?.optJSONArray("list")
                if (list == null || list.length() == 0) break
                val items = list.objs()
                out.addAll(items)
                endId = items.last().optString("id")
                progress("$label を取得中… 計${out.size}件")
                page++
                Thread.sleep(500)
            }
        }
        return out
    }

    private fun httpGet(u: String): JSONObject {
        repeat(4) {
            val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 15000
            c.readTimeout = 15000
            val body = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
            val j = JSONObject(body)
            when (j.optInt("retcode")) {
                0 -> return j
                -110 -> Thread.sleep(3000)
                -101 -> throw Exception("リンクの有効期限が切れています。ゲームで跳躍履歴を開き直して、新しいリンクを取得してください")
                -100 -> throw Exception("リンクの認証キーが正しくありません。リンクを取得し直してください")
                else -> throw Exception("取得に失敗しました: " + j.optString("message"))
            }
        }
        throw Exception("アクセスが集中しています。しばらくしてからやり直してください")
    }

    /** PC用ツールが書き出したUIGF v4 / SRGF のJSONを取り込む */
    fun importWarp(txt: String): String {
        val o = try { JSONObject(txt) } catch (e: Exception) { return "JSONとして読み込めませんでした" }
        val src = o.optJSONArray("list") ?: o.optJSONArray("hkrpg")?.optJSONObject(0)?.optJSONArray("list")
        if (src == null || src.length() == 0) return "履歴データが見つかりません(UIGF/SRGF形式のJSONが必要です)"
        return ingest(src.objs())
    }

    fun ingest(items: List<JSONObject>): String {
        if (items.isEmpty()) return "履歴データが見つかりませんでした"
        if (items.none { it.optString("rank_type").isNotEmpty() }) return "★ランクが含まれていないJSONです。SRGF形式か、名前・ランク入りで書き出してください"
        var add = 0
        items.forEach { r ->
            val id = r.optString("id")
            if (id.isNotEmpty() && !raw.containsKey(id)) {
                raw[id] = JSONObject().put("t", r.optString("gacha_type")).put("d", r.optString("time"))
                    .put("n", r.optString("name")).put("i", r.optString("item_id"))
                    .put("k", r.optString("rank_type").toIntOrNull() ?: 0)
                add++
            }
        }
        val bm = mapOf("11" to "char", "12" to "lc", "1" to "std")
        val recs = raw.entries.filter { bm.containsKey(it.value.getString("t")) }
            .sortedWith(compareBy<Map.Entry<String, JSONObject>>({ it.value.getString("d") }, { it.key.length }, { it.key }))
        val cnt = mutableMapOf("char" to 0, "lc" to 0, "std" to 0)
        val last = mutableMapOf<String, String>()
        val logs = mutableListOf<Pull>()
        val own = mutableMapOf<String, Int>()
        for (e in recs) {
            val v = e.value
            val b = bm.getValue(v.getString("t"))
            cnt[b] = cnt.getValue(b) + 1
            last[b] = v.getString("d")
            if (v.getInt("k") == 5) {
                val nm = v.getString("n").ifEmpty { "ID" + v.getString("i") }
                logs.add(Pull(uid(), v.getString("d").take(10), b, cnt.getValue(b), nm, cnt.getValue(b), false, true))
                cnt[b] = 0
                if (v.getString("i").length == 4) own[nm] = (own[nm] ?: 0) + 1
            }
        }
        for ((b, n) in cnt) if (n > 0) logs.add(Pull(uid(), (last[b] ?: today()).take(10), b, n, "", 0, false, true))
        logs.sortBy { it.d }
        pulls.removeAll { it.imp }
        pulls.addAll(logs)
        rebuild()
        var nr = 0
        for ((n, c) in own) if (roster.none { it.name == n }) { roster.add(Chr(uid(), n, minOf(6, c - 1), 0)); nr++ }
        save()
        return "${add}件を追加(累計${raw.size}件)。★5の履歴${logs.count { it.name.isNotEmpty() }}件、凸・餅に新規${nr}体を追加しました。"
    }
}

// ---------- UI ----------
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val st = Store(getSharedPreferences("hsr", Context.MODE_PRIVATE), applicationContext)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { App(st) }
            }
        }
    }
}

@Composable
fun App(st: Store) {
    var tab by remember { mutableIntStateOf(0) }
    val names = listOf("収支", "ガチャ", "凸・餅", "設定")
    val marks = listOf("✦", "★", "凸", "◇")
    Scaffold(bottomBar = {
        NavigationBar {
            names.forEachIndexed { i, n ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(marks[i]) }, label = { Text(n) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> LedgerScreen(st)
                1 -> PullScreen(st)
                2 -> RosterScreen(st)
                else -> SettingsScreen()
            }
        }
    }
}

@Composable
fun NumField(label: String, v: String, mod: Modifier = Modifier, icon: Int? = null, on: (String) -> Unit) {
    val lead: (@Composable () -> Unit)? = if (icon == null) null else ({ Image(painterResource(icon), contentDescription = null, modifier = Modifier.size(26.dp)) })
    OutlinedTextField(
        value = v, onValueChange = { on(it.filter { c -> c.isDigit() }) }, label = { Text(label) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = mod,
        leadingIcon = lead
    )
}

@Composable
fun Stat(icon: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, fontSize = 13.sp)
    }
}

fun dv(v: Int, prev: Int?): String = "$v" + if (prev != null && v != prev) " (${signed(v - prev)})" else ""

@Composable
fun Sec(title: String, body: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            body()
        }
    }
}

@Composable
fun LedgerScreen(st: Store) {
    val ord = st.ledger.sortedBy { it.d }
    val cur = ord.lastOrNull()
    var d by remember { mutableStateOf(today()) }
    var note by remember { mutableStateOf("") }
    var j by remember { mutableStateOf(cur?.j?.toString() ?: "") }
    var p by remember { mutableStateOf(cur?.p?.toString() ?: "") }
    var s by remember { mutableStateOf(cur?.s?.toString() ?: "") }
    val run = ord.mapIndexed { i, e -> Triple(e, ord.getOrNull(i - 1), i) }
    val base = Math.floorDiv(cur?.j ?: 0, 160)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Sec("限定ガチャを回せる回数(星玉÷160 + 専用チケット)") {
                Text("${base + (cur?.s ?: 0)} 回", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("恒常ガチャ: ${base + (cur?.p ?: 0)}回(星玉÷160 + 星軌チケット)")
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Stat(R.drawable.ic_jade, "${cur?.j ?: 0}")
                    Stat(R.drawable.ic_pass, "${cur?.p ?: 0}")
                    Stat(R.drawable.ic_special, "${cur?.s ?: 0}")
                }
            }
        }
        item {
            Sec("限定ガチャを回せる回数の推移") {
                TrendChart(run.map { Math.floorDiv(it.first.j, 160) + it.first.s }, run.map { it.first.d })
            }
        }
        item {
            Sec("今の手持ち総数を記録") {
                Text("入手した数ではなく、ゲーム内に表示されている現在の合計を入力します。同じ日付は上書きされます。", fontSize = 12.sp)
                OutlinedTextField(d, { d = it }, label = { Text("日付 (yyyy-MM-dd)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("メモ(任意)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                NumField("星玉", j, Modifier.fillMaxWidth(), R.drawable.ic_jade) { j = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("星軌", p, Modifier.weight(1f), R.drawable.ic_pass) { p = it }
                    NumField("専用", s, Modifier.weight(1f), R.drawable.ic_special) { s = it }
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    val e = Led(uid(), d.ifBlank { today() }, note.trim(), j.toIntOrNull() ?: 0, p.toIntOrNull() ?: 0, s.toIntOrNull() ?: 0)
                    val i = st.ledger.indexOfFirst { it.d == e.d }
                    if (i >= 0) st.ledger[i] = e.copy(id = st.ledger[i].id) else st.ledger.add(e)
                    st.save()
                    note = ""
                }) { Text("記録") }
            }
        }
        item {
            Sec("履歴") { if (run.isEmpty()) Text("まだ記録がありません") }
        }
        items(run.reversed(), key = { it.first.id }) { (e, pv, _) ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.d + if (e.note.isNotEmpty()) " / ${e.note}" else "", fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Stat(R.drawable.ic_jade, dv(e.j, pv?.j))
                            Stat(R.drawable.ic_pass, dv(e.p, pv?.p))
                            Stat(R.drawable.ic_special, dv(e.s, pv?.s))
                        }
                        Text("限定 ${Math.floorDiv(e.j, 160) + e.s}回 / 恒常 ${Math.floorDiv(e.j, 160) + e.p}回", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { st.ledger.removeAll { it.id == e.id }; st.save() }) { Text("削除") }
                }
            }
        }
    }
}

fun dl(label: String, v: Int, prev: Int?): String = "$label $v" + if (prev != null && v != prev) " (${signed(v - prev)})" else ""

@Composable
fun TrendChart(v: List<Int>, labels: List<String>) {
    if (v.size < 2) {
        Text("2件以上記録すると推移グラフが出ます", fontSize = 12.sp)
    } else {
        val line = MaterialTheme.colorScheme.primary
        val axis = MaterialTheme.colorScheme.outline
        val mx = maxOf(v.max(), 1)
        val mn = minOf(v.min(), 0)
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val w = size.width
            val h = size.height
            val range = (mx - mn).coerceAtLeast(1).toFloat()
            fun px(i: Int) = i.toFloat() / (v.size - 1) * w
            fun py(c: Int) = h - (c - mn) / range * h
            drawLine(axis, Offset(0f, h), Offset(w, h), strokeWidth = 2f)
            val path = Path()
            v.forEachIndexed { i, c -> if (i == 0) path.moveTo(px(i), py(c)) else path.lineTo(px(i), py(c)) }
            drawPath(path, line, style = Stroke(width = 6f))
            drawCircle(line, 10f, Offset(px(v.size - 1), py(v.last())))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(labels.first().drop(5), fontSize = 11.sp)
            Text("最大 ${mx}回 / 最新 ${v.last()}回", fontSize = 11.sp)
            Text(labels.last().drop(5), fontSize = 11.sp)
        }
    }
}

/** キャラ(ID4桁)/光円錐(ID5桁)のアイコンをネットから表示。取得できなければ空の枠 */
@Composable
fun GameImg(id: String?, size: Dp) {
    val shape = RoundedCornerShape(8.dp)
    val base = Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
    if (id.isNullOrEmpty()) {
        Box(base)
    } else {
        val kind = if (id.length == 5) "light_cone" else "character"
        AsyncImage(
            model = "https://raw.githubusercontent.com/Mar-7th/StarRailRes/master/icon/$kind/$id.png",
            contentDescription = null,
            modifier = base
        )
    }
}

fun lcLabel(n: Int): String = when (n) {
    0 -> "餅なし"
    1 -> "餅 無凸"
    else -> "餅 ${n - 1}凸" + if (n == 5) "(完凸)" else ""
}

fun signed(v: Int) = if (v > 0) "+$v" else "$v"

@Composable
fun PullScreen(st: Store) {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf("") }
    var banner by remember { mutableStateOf("char") }
    var count by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var pos by remember { mutableStateOf("") }
    var lost by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var lmsg by remember { mutableStateOf("") }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            msg = try {
                val t = ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                st.importWarp(t)
            } catch (e: Exception) {
                "ファイルを読み込めませんでした"
            }
        }
    }

    val total = st.pulls.sumOf { it.c }
    val ids = st.nameIds()
    val five = st.pulls.count { it.name.isNotEmpty() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Sec("天井カウント") {
                BANNERS.forEach { (k, label) ->
                    val p = st.pity[k] ?: Pity()
                    val max = MAXP.getValue(k)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text("${p.n} / $max" + if (p.g) "  次は確定" else "")
                        if (k != "std") TextButton(onClick = { st.pity = st.pity + (k to p.copy(g = !p.g)); st.save() }) { Text("確定切替") }
                    }
                    LinearProgressIndicator(progress = { (p.n.toFloat() / max).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
                Text("累計 ${total}連 / ★5 ${five}体" + if (five > 0) " / 平均 %.1f連".format(total.toFloat() / five) else "", fontSize = 12.sp)
            }
        }
        item {
            Sec("ガチャを記録") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BANNERS.forEach { (k, label) -> FilterChip(selected = banner == k, onClick = { banner = k }, label = { Text(label) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("回数", count, Modifier.weight(1f)) { count = it }
                    NumField("何連目に★5", pos, Modifier.weight(1f)) { pos = it }
                }
                OutlinedTextField(name, { name = it }, label = { Text("★5の名前(出たときだけ)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = lost, onCheckedChange = { lost = it })
                    Text("すり抜けた")
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    val c = count.toIntOrNull() ?: 0
                    val ps = pos.toIntOrNull() ?: 0
                    if (c >= 1) {
                        if (name.isNotBlank() && ps !in 1..c) {
                            msg = "「何連目」は1〜回数の範囲で入力してください"
                        } else {
                            st.addPull(Pull(uid(), today(), banner, c, name.trim(), if (name.isBlank()) 0 else ps, lost, false))
                            count = ""; pos = ""; name = ""; lost = false; msg = ""
                        }
                    }
                }) { Text("記録") }
                if (msg.isNotEmpty()) Text(msg, color = MaterialTheme.colorScheme.primary)
            }
        }
        item {
            Sec("リンクから自動取得") {
                Text("PCで取得した跳躍履歴のリンクを貼り付けて「取得」を押します。リンクには認証キーが含まれるので、他人に見せないでください。", fontSize = 12.sp)
                OutlinedTextField(link, { link = it }, label = { Text("跳躍履歴のリンク") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                Button(modifier = Modifier.fillMaxWidth(), enabled = !busy && link.isNotBlank(), onClick = {
                    busy = true
                    lmsg = "取得を開始しました…"
                    st.fetchFromLink(link, { lmsg = it }, { lmsg = it; busy = false; link = "" })
                }) { Text(if (busy) "取得中…" else "取得") }
                if (lmsg.isNotEmpty()) Text(lmsg, color = MaterialTheme.colorScheme.primary)
            }
        }
        item {
            Sec("PC版の履歴を取り込む") {
                Text("PC用ツールで書き出したUIGF/SRGFのJSONを選びます。何度取り込んでも重複しません。", fontSize = 12.sp)
                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { pick.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("JSONファイルを選ぶ") }
            }
        }
        items(st.pulls.reversed(), key = { it.id }) { l ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (l.name.isNotEmpty()) {
                        GameImg(ids[l.name], 44.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (l.name.isNotEmpty()) "★5 ${l.name}" + if (l.lost) " (すり抜け)" else "" else "★5なし",
                            fontWeight = if (l.name.isNotEmpty()) FontWeight.Bold else FontWeight.Normal)
                        Text("${l.d} / ${BANNERS.first { it.first == l.b }.second} / ${l.c}連" + if (l.name.isNotEmpty()) " / ${l.pos}連目" else "",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { st.pulls.remove(l); st.rebuild(); st.save() }) { Text("削除") }
                }
            }
        }
    }
}

@Composable
fun RosterScreen(st: Store) {
    var name by remember { mutableStateOf("") }
    var e by remember { mutableStateOf("0") }
    var lc by remember { mutableStateOf("0") }
    val lcs = st.lcCounts()
    val ids = st.nameIds()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Sec("キャラを追加") {
                OutlinedTextField(name, { name = it }, label = { Text("名前") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("凸 (0-6)", e, Modifier.weight(1f)) { e = it }
                    NumField("餅 (0なし 1無凸 5=4凸)", lc, Modifier.weight(1f)) { lc = it }
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = {
                    if (name.isNotBlank()) {
                        st.roster.add(Chr(uid(), name.trim(), (e.toIntOrNull() ?: 0).coerceIn(0, 6), (lc.toIntOrNull() ?: 0).coerceIn(0, 5)))
                        st.save(); name = ""; e = "0"; lc = "0"
                    }
                }) { Text("追加") }
            }
        }
        item { Text("所持キャラ (${st.roster.size})", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(st.roster.sortedBy { it.name }, key = { it.id }) { r ->
            fun upd(n: Chr) { val i = st.roster.indexOfFirst { it.id == r.id }; if (i >= 0) { st.roster[i] = n; st.save() } }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GameImg(ids[r.name], 52.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(r.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        TextButton(onClick = { st.roster.removeAll { it.id == r.id }; st.save() }) { Text("削除") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("凸 ${r.e}/6", Modifier.weight(1f))
                        OutlinedButton(onClick = { upd(r.copy(e = maxOf(0, r.e - 1))) }) { Text("−") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { upd(r.copy(e = minOf(6, r.e + 1))) }) { Text("＋") }
                    }
                    val eff = if (r.lcName.isNotEmpty()) minOf(5, lcs[r.lcName] ?: 0) else r.lc
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (r.lcName.isNotEmpty()) {
                            GameImg(ids[r.lcName], 44.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(lcLabel(eff), Modifier.weight(1f))
                        if (r.lcName.isEmpty()) {
                            OutlinedButton(onClick = { upd(r.copy(lc = maxOf(0, r.lc - 1))) }) { Text("−") }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = { upd(r.copy(lc = minOf(5, r.lc + 1))) }) { Text("＋") }
                        }
                    }
                    var open by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { open = true }) {
                            Text(if (r.lcName.isEmpty()) "光円錐を履歴から割り当て" else "光円錐: ${r.lcName}")
                        }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            if (lcs.isEmpty()) DropdownMenuItem(text = { Text("履歴に★5光円錐がありません") }, onClick = { open = false })
                            lcs.keys.sorted().forEach { n ->
                                DropdownMenuItem(
                                    text = { Text("$n (${lcLabel(minOf(5, lcs[n] ?: 0))})") },
                                    onClick = { upd(r.copy(lcName = n)); open = false }
                                )
                            }
                            if (r.lcName.isNotEmpty()) DropdownMenuItem(text = { Text("割り当てを解除") }, onClick = { upd(r.copy(lcName = "")); open = false })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var scrim by remember { mutableFloatStateOf(WidgetBg.scrim(ctx).toFloat()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            picked = WidgetBg.decode(ctx, uri)
            failed = picked == null
        }
    }
    val preview = remember(tick) { WidgetBg.render(ctx) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Sec("ウィジェットの背景") {
                if (preview != null) {
                    Image(preview.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxWidth())
                } else {
                    Text("いまは標準の背景(チケット)です。", fontSize = 13.sp)
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = { pick.launch(arrayOf("image/*")) }) { Text("画像を選んで切り抜く") }
                if (failed) Text("画像を読み込めませんでした", color = MaterialTheme.colorScheme.error)
                if (preview != null) {
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                        WidgetBg.reset(ctx); tick++; HsrWidget.refresh(ctx)
                    }) { Text("標準の背景に戻す") }
                }
                Text("文字の読みやすさ(左側のグラデーション) ${scrim.toInt()}%", fontSize = 12.sp)
                Slider(
                    value = scrim, onValueChange = { scrim = it }, valueRange = 0f..100f,
                    onValueChangeFinished = { WidgetBg.setScrim(ctx, scrim.toInt()); tick++; HsrWidget.refresh(ctx) }
                )
                Text("切り抜きの後、ホーム画面のウィジェットにも反映されます。", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    picked?.let { b ->
        CropDialog(b, onCancel = { picked = null }) { l, t, w, h ->
            WidgetBg.saveCrop(ctx, b, l, t, w, h)
            picked = null
            tick++
            HsrWidget.refresh(ctx)
        }
    }
}

@Composable
fun CropDialog(bmp: Bitmap, onCancel: () -> Unit, onDone: (Float, Float, Float, Float) -> Unit) {
    val img = remember(bmp) { bmp.asImageBitmap() }
    val margin = with(LocalDensity.current) { 16.dp.toPx() }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var z by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    val bw = bmp.width.toFloat()
    val bh = bmp.height.toFloat()
    val fw = maxOf(1f, box.width - margin * 2)
    val fh = fw / WidgetBg.RATIO
    val s0 = maxOf(fw / bw, fh / bh)
    val s = s0 * z

    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Text("ドラッグで動かし、ピンチで拡大・縮小します", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { box = it }) {
                Canvas(Modifier.fillMaxSize().pointerInput(box) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        z = (z * zoom).coerceIn(1f, 6f)
                        val sc = s0 * z
                        val mx = maxOf(0f, (bw * sc - fw) / 2f)
                        val my = maxOf(0f, (bh * sc - fh) / 2f)
                        ox = (ox + pan.x).coerceIn(-mx, mx)
                        oy = (oy + pan.y).coerceIn(-my, my)
                    }
                }) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val dw = bw * s
                    val dh = bh * s
                    drawImage(
                        img,
                        dstOffset = IntOffset((cx + ox - dw / 2f).roundToInt(), (cy + oy - dh / 2f).roundToInt()),
                        dstSize = IntSize(dw.roundToInt(), dh.roundToInt())
                    )
                    val l = cx - fw / 2f
                    val t = cy - fh / 2f
                    clipRect(l, t, l + fw, t + fh, ClipOp.Difference) { drawRect(Color(0xB3000000)) }
                    drawRect(Color.White, topLeft = Offset(l, t), size = Size(fw, fh), style = Stroke(width = 3f))
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(modifier = Modifier.weight(1f), onClick = onCancel) { Text("キャンセル") }
                Button(modifier = Modifier.weight(1f), onClick = {
                    val cxb = bw / 2f - ox / s
                    val cyb = bh / 2f - oy / s
                    onDone(cxb - fw / s / 2f, cyb - fh / s / 2f, fw / s, fh / s)
                }) { Text("この範囲に決定") }
            }
        }
    }
}
