package kr.ddalkkak.cal

import android.content.Context
import android.os.Handler
import android.os.Looper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.YearMonth
import java.util.concurrent.TimeUnit

class NotionError(msg: String) : Exception(msg)

/** 노션 API 직접 호출 (todolist 2 DB 의 속성 이름 기준) */
object Notion {
    const val P_TITLE = "이름"
    const val P_DATE = "마감일"
    const val P_DONE = "완료"
    const val P_KIND = "구분"
    const val P_TYPE = "분류"
    const val P_DDAY = "D-day"
    fun typeName(t: String) = if (t == "personal") "개인" else "업무"

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()

    private fun friendly(code: Int, body: String): String {
        val msg = try {
            JSONObject(body).optString("message", "")
        } catch (e: Exception) {
            ""
        }
        return when (code) {
            401 -> "토큰이 올바르지 않습니다 (설정에서 다시 입력하세요)"
            403 -> "이 통합에는 권한이 없습니다"
            404 -> "DB를 찾을 수 없습니다. 노션 DB의 ··· > 연결 에서 통합을 추가했는지 확인하세요"
            429 -> "요청이 많아 잠시 후 다시 시도하세요"
            else -> if (msg.isNotEmpty()) "노션 오류($code): $msg" else "노션 오류($code)"
        }
    }

    private fun call(token: String, method: String, path: String, body: JSONObject? = null): JSONObject {
        val rb = if (method == "GET") null else (body ?: JSONObject()).toString().toRequestBody(JSON_TYPE)
        val req = Request.Builder()
            .url("https://api.notion.com/v1$path")
            .method(method, rb)
            .header("Authorization", "Bearer " + token.trim())
            .header("Notion-Version", "2022-06-28")
            .build()
        val result: JSONObject
        try {
            result = client.newCall(req).execute().use { r ->
                val s = r.body?.string() ?: ""
                if (!r.isSuccessful) throw NotionError(friendly(r.code, s))
                if (s.isEmpty()) JSONObject() else JSONObject(s)
            }
        } catch (e: IOException) {
            throw NotionError("인터넷 연결을 확인하세요")
        }
        return result
    }

    private fun dbPath(db: String) = db.replace("-", "")

    private fun parse(page: JSONObject): Ev? {
        val props = page.optJSONObject("properties") ?: return null
        val tArr = props.optJSONObject(P_TITLE)?.optJSONArray("title") ?: JSONArray()
        val sb = StringBuilder()
        for (i in 0 until tArr.length()) sb.append(tArr.getJSONObject(i).optString("plain_text", ""))
        val date = props.optJSONObject(P_DATE)?.optJSONObject("date") ?: return null
        val start = date.optString("start", "")
        if (start.length < 10) return null
        val end = if (date.isNull("end")) "" else date.optString("end", "")
        val done = props.optJSONObject(P_DONE)?.optBoolean("checkbox", false) ?: false
        val kind = props.optJSONObject(P_KIND)?.optJSONObject("select")?.optString("name", "") ?: ""
        val tn = props.optJSONObject(P_TYPE)?.optJSONObject("select")?.optString("name", "") ?: ""
        val type = when (tn) { "개인" -> "personal"; "업무" -> "work"; else -> "" }
        val title = sb.toString().ifEmpty { "(제목 없음)" }
        val dday = props.optJSONObject(P_DDAY)?.optBoolean("checkbox", false) ?: false
        return Ev(page.getString("id"), title, start, end, done, kind, type, dday)
    }

    fun query(token: String, db: String, from: String, to: String): List<Ev> {
        val out = ArrayList<Ev>()
        var cursor: String? = null
        do {
            val filter = JSONObject().put(
                "and", JSONArray()
                    .put(JSONObject().put("property", P_DATE).put("date", JSONObject().put("on_or_after", from)))
                    .put(JSONObject().put("property", P_DATE).put("date", JSONObject().put("on_or_before", to)))
            )
            val body = JSONObject()
                .put("page_size", 100)
                .put("filter", filter)
                .put("sorts", JSONArray().put(JSONObject().put("property", P_DATE).put("direction", "ascending")))
            if (cursor != null) body.put("start_cursor", cursor)
            val res = call(token, "POST", "/databases/${dbPath(db)}/query", body)
            val arr = res.optJSONArray("results") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val ev = parse(arr.getJSONObject(i))
                if (ev != null) out.add(ev)
            }
            cursor = if (res.optBoolean("has_more", false)) res.optString("next_cursor", "") else null
            if (cursor != null && cursor.isEmpty()) cursor = null
        } while (cursor != null)
        return out
    }

    private fun props(title: String, start: String, end: String, kind: String, done: Boolean?, type: String?, dday: Boolean? = null): JSONObject {
        val p = JSONObject()
        p.put(
            P_TITLE,
            JSONObject().put("title", JSONArray().put(JSONObject().put("text", JSONObject().put("content", title))))
        )
        val d = JSONObject().put("start", start)
        d.put("end", if (end.isEmpty()) JSONObject.NULL else end)
        p.put(P_DATE, JSONObject().put("date", d))
        p.put(
            P_KIND,
            JSONObject().put("select", if (kind.isEmpty()) JSONObject.NULL else JSONObject().put("name", kind))
        )
        if (done != null) p.put(P_DONE, JSONObject().put("checkbox", done))
        if (type != null) p.put(P_TYPE, JSONObject().put("select", JSONObject().put("name", typeName(type))))
        if (dday != null) p.put(P_DDAY, JSONObject().put("checkbox", dday))
        return p
    }

    /** 새 일정을 만들고 노션 페이지 id 를 돌려준다 */
    fun create(token: String, db: String, title: String, start: String, end: String, kind: String, type: String? = null, dday: Boolean? = null, body: String? = null): String {
        val b0 = JSONObject()
            .put("parent", JSONObject().put("database_id", dbPath(db)))
            .put("properties", props(title, start, end, kind, false, type, dday))
        if (!body.isNullOrBlank()) bodyBlocks(body).let { if (it.length() > 0) b0.put("children", it) }
        return call(token, "POST", "/pages", b0).optString("id", "")
    }

    fun update(token: String, id: String, title: String, start: String, end: String, kind: String, done: Boolean, type: String? = null, dday: Boolean? = null) {
        call(token, "PATCH", "/pages/${dbPath(id)}", JSONObject().put("properties", props(title, start, end, kind, done, type, dday)))
    }

    fun setDone(token: String, id: String, done: Boolean) {
        val p = JSONObject().put(P_DONE, JSONObject().put("checkbox", done))
        call(token, "PATCH", "/pages/${dbPath(id)}", JSONObject().put("properties", p))
    }

    /** 노션 휴지통으로 보낸다(노션에서 복구 가능) */
    fun archive(token: String, id: String) {
        call(token, "PATCH", "/pages/${dbPath(id)}", JSONObject().put("archived", true))
    }

    /** 휴지통으로 보낸 일정을 되살린다 */
    fun restore(token: String, id: String) {
        call(token, "PATCH", "/pages/${dbPath(id)}", JSONObject().put("archived", false))
    }

    /** 구분(그룹) 목록에 새 항목을 추가한다. 기존 항목은 id·색을 그대로 보내 유지한다 */
    fun addKind(token: String, db: String, name: String) {
        val res = call(token, "GET", "/databases/${dbPath(db)}")
        val cur = res.optJSONObject("properties")?.optJSONObject(P_KIND)?.optJSONObject("select")?.optJSONArray("options") ?: JSONArray()
        val all = JSONArray()
        for (i in 0 until cur.length()) {
            val o = cur.getJSONObject(i)
            if (o.optString("name") == name) return
            all.put(JSONObject().put("id", o.optString("id")).put("name", o.optString("name")).put("color", o.optString("color", "default")))
        }
        all.put(JSONObject().put("name", name))
        val body = JSONObject().put("properties", JSONObject().put(P_KIND, JSONObject().put("select", JSONObject().put("options", all))))
        call(token, "PATCH", "/databases/${dbPath(db)}", body)
    }

    /** DB 에 "분류"(업무/개인) 선택 속성이 없으면 만든다. 같은 이름의 다른 형식 속성이 있으면 false */
    fun ensureTypeProp(token: String, db: String): Boolean {
        val res = call(token, "GET", "/databases/${dbPath(db)}")
        val ex = res.optJSONObject("properties")?.optJSONObject(P_TYPE)
        if (ex != null) return ex.optString("type") == "select"
        val opts = JSONArray()
            .put(JSONObject().put("name", "업무").put("color", "blue"))
            .put(JSONObject().put("name", "개인").put("color", "green"))
        val body = JSONObject().put("properties", JSONObject().put(P_TYPE, JSONObject().put("select", JSONObject().put("options", opts))))
        call(token, "PATCH", "/databases/${dbPath(db)}", body)
        return true
    }

    /** DB 에 "D-day" 체크박스 속성이 없으면 만든다 */
    fun ensureDdayProp(token: String, db: String): Boolean {
        val res = call(token, "GET", "/databases/${dbPath(db)}")
        val ex = res.optJSONObject("properties")?.optJSONObject(P_DDAY)
        if (ex != null) return ex.optString("type") == "checkbox"
        call(token, "PATCH", "/databases/${dbPath(db)}", JSONObject().put("properties", JSONObject().put(P_DDAY, JSONObject().put("checkbox", JSONObject()))))
        return true
    }

    // ── 페이지 본문(번호 목록 · 글머리 · 체크 · 일반 글, 들여쓰기 2단계까지, 굵게) ──
    class Body(val text: String, val locked: Boolean)

    private const val IND = "   "   // 들여쓰기 한 단계(공백 3칸)

    private fun richToText(arr: JSONArray?): Pair<String, Boolean> {
        var ok = true
        val sb = StringBuilder()
        if (arr != null) for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val a = r.optJSONObject("annotations")
            val t = r.optString("plain_text", "")
            if (a != null && (a.optBoolean("italic") || a.optBoolean("strikethrough") || a.optBoolean("underline") || a.optBoolean("code") || a.optString("color", "default") != "default")) ok = false
            if (!r.isNull("href")) ok = false
            if (t.isNotEmpty() && a != null && a.optBoolean("bold")) sb.append("**").append(t).append("**") else sb.append(t)
        }
        return sb.toString().replace("****", "") to ok
    }

    private fun listChildren(token: String, id: String): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        var cursor: String? = null
        do {
            val res = call(token, "GET", "/blocks/${dbPath(id)}/children?page_size=100" + (if (cursor != null) "&start_cursor=$cursor" else ""))
            val a = res.optJSONArray("results") ?: JSONArray()
            for (i in 0 until a.length()) out.add(a.getJSONObject(i))
            cursor = if (res.optBoolean("has_more", false)) res.optString("next_cursor", "").ifEmpty { null } else null
        } while (cursor != null)
        return out
    }

    /** 페이지 본문을 편집용 글로 읽는다. 표·이미지·제목·서식 등 앱이 못 다루는 블록이 있으면 locked */
    fun readBody(token: String, pageId: String): Body {
        val lines = ArrayList<String>()
        var locked = false
        fun walk(id: String, level: Int) {
            var n = 0
            for (b in listChildren(token, id)) {
                val type = b.optString("type")
                val o = b.optJSONObject(type)
                if (type !in setOf("paragraph", "bulleted_list_item", "numbered_list_item", "to_do") || o == null) { locked = true; continue }
                val (txt, ok) = richToText(o.optJSONArray("rich_text"))
                if (!ok) locked = true
                n = if (type == "numbered_list_item") n + 1 else 0
                val mark = when (type) {
                    "numbered_list_item" -> "$n. "
                    "bulleted_list_item" -> "• "
                    "to_do" -> if (o.optBoolean("checked")) "☑ " else "☐ "
                    else -> ""
                }
                lines.add(IND.repeat(level) + mark + txt)
                if (b.optBoolean("has_children")) {
                    if (level >= 2) locked = true else walk(b.getString("id"), level + 1)
                }
            }
        }
        walk(pageId, 0)
        while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.size - 1)
        return Body(lines.joinToString("\n"), locked)
    }

    private val LINE_RE = Regex("^( *)(\\d+[.)]|[-•*]|☐|☑)(?: (.*))?$")

    private fun rich(text: String): JSONArray {
        val arr = JSONArray()
        val parts = text.split("**")
        for ((i, p) in parts.withIndex()) {
            if (p.isEmpty()) continue
            val bold = i % 2 == 1 && parts.size % 2 == 1   // ** 가 짝이 안 맞으면 굵게 처리 안 함
            for (chunk in p.chunked(1900)) {
                val o = JSONObject().put("type", "text").put("text", JSONObject().put("content", chunk))
                if (bold) o.put("annotations", JSONObject().put("bold", true))
                arr.put(o)
            }
        }
        return arr
    }

    /** 편집용 글 → 노션 블록 목록(들여쓴 줄은 바로 위 항목의 하위 항목) */
    fun bodyBlocks(text: String): JSONArray {
        val top = JSONArray()
        val stack = ArrayList<JSONObject>()   // 각 단계의 마지막 블록의 타입 객체
        var prev = -1
        for (raw in text.replace("\t", IND).split("\n")) {
            val m = LINE_RE.matchEntire(raw.trimEnd())
            val spaces = (m?.groupValues?.get(1) ?: raw.takeWhile { it == ' ' }).length
            var level = minOf(2, spaces / 3)
            level = minOf(level, prev + 1)
            if (stack.size == 0) level = 0
            val mark = m?.groupValues?.get(2) ?: ""
            val content = if (m != null) (m.groups[3]?.value ?: "") else raw.trim()
            val type = when {
                mark.isEmpty() -> "paragraph"
                mark == "☐" || mark == "☑" -> "to_do"
                mark[0].isDigit() -> "numbered_list_item"
                else -> "bulleted_list_item"
            }
            val o = JSONObject().put("rich_text", rich(content))
            if (type == "to_do") o.put("checked", mark == "☑")
            val blk = JSONObject().put("object", "block").put("type", type).put(type, o)
            if (level == 0) top.put(blk)
            else {
                val parent = stack[level - 1]
                val ch = parent.optJSONArray("children") ?: JSONArray().also { parent.put("children", it) }
                ch.put(blk)
            }
            while (stack.size > level) stack.removeAt(stack.size - 1)
            stack.add(o)
            prev = level
        }
        // 맨 끝의 빈 일반 줄은 버린다
        while (top.length() > 0) {
            val l = top.getJSONObject(top.length() - 1)
            val t = l.getString("type")
            if (t == "paragraph" && l.getJSONObject(t).getJSONArray("rich_text").length() == 0 && !l.getJSONObject(t).has("children")) top.remove(top.length() - 1) else break
        }
        return top
    }

    /** 본문을 바꾼다: 새 블록을 먼저 붙인 뒤 예전 블록을 지운다(중간에 실패해도 내용이 사라지지 않게) */
    fun writeBody(token: String, pageId: String, text: String) {
        val old = listChildren(token, pageId).map { it.getString("id") }
        val blocks = bodyBlocks(text)
        if (blocks.length() > 100) throw NotionError("본문 항목이 너무 많아요 (최대 100줄)")
        if (blocks.length() > 0) call(token, "PATCH", "/blocks/${dbPath(pageId)}/children", JSONObject().put("children", blocks))
        for (id in old) { call(token, "DELETE", "/blocks/${dbPath(id)}"); Thread.sleep(120) }
    }

    /** D-day 로 표시했고 아직 안 끝난(오늘 이후) 일정, 가까운 순 */
    fun queryDday(token: String, db: String): List<Ev> {
        val filter = JSONObject().put("and", JSONArray()
            .put(JSONObject().put("property", P_DDAY).put("checkbox", JSONObject().put("equals", true)))
            .put(JSONObject().put("property", P_DATE).put("date", JSONObject().put("on_or_after", java.time.LocalDate.now().toString()))))
        val body = JSONObject().put("page_size", 30).put("filter", filter)
            .put("sorts", JSONArray().put(JSONObject().put("property", P_DATE).put("direction", "ascending")))
        val arr = call(token, "POST", "/databases/${dbPath(db)}/query", body).optJSONArray("results") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it)) }
    }

    /** 제목·그룹·날짜로 찾기. text 가 날짜(2026-12-03, 12/3, 12.3)이면 그 날 일정도 함께 */
    fun search(token: String, db: String, text: String, kinds: List<String>): List<Ev> {
        val or = JSONArray()
        or.put(JSONObject().put("property", P_TITLE).put("title", JSONObject().put("contains", text)))
        for (k in kinds) if (k.contains(text, true)) or.put(JSONObject().put("property", P_KIND).put("select", JSONObject().put("equals", k)))
        parseDay(text)?.let { d -> or.put(JSONObject().put("property", P_DATE).put("date", JSONObject().put("equals", d.toString()))) }
        val out = ArrayList<Ev>()
        var cursor: String? = null
        do {
            val body = JSONObject().put("page_size", 100).put("filter", JSONObject().put("or", or))
                .put("sorts", JSONArray().put(JSONObject().put("property", P_DATE).put("direction", "descending")))
            if (cursor != null) body.put("start_cursor", cursor)
            val res = call(token, "POST", "/databases/${dbPath(db)}/query", body)
            val arr = res.optJSONArray("results") ?: JSONArray()
            for (i in 0 until arr.length()) parse(arr.getJSONObject(i))?.let { out.add(it) }
            cursor = if (res.optBoolean("has_more", false) && out.size < 200) res.optString("next_cursor", "") else null
            if (cursor != null && cursor.isEmpty()) cursor = null
        } while (cursor != null)
        return out
    }

    fun parseDay(s: String): java.time.LocalDate? {
        val t = s.trim()
        try { return java.time.LocalDate.parse(t) } catch (e: Exception) {}
        val m = Regex("^(?:(\\d{4})[./-])?(\\d{1,2})[./-](\\d{1,2})$").find(t) ?: return null
        return try {
            java.time.LocalDate.of(m.groupValues[1].ifEmpty { java.time.LocalDate.now().year.toString() }.toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        } catch (e: Exception) { null }
    }

    /** 한 그룹의 모든 일정에 같은 "분류"를 적어 둔다. 바꾼 개수를 돌려준다 */
    fun setTypeForKind(token: String, db: String, kind: String, type: String): Int {
        var cursor: String? = null
        var n = 0
        do {
            val body = JSONObject().put("page_size", 100)
                .put("filter", JSONObject().put("property", P_KIND).put("select", JSONObject().put("equals", kind)))
            if (cursor != null) body.put("start_cursor", cursor)
            val res = call(token, "POST", "/databases/${dbPath(db)}/query", body)
            val arr = res.optJSONArray("results") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val pg = arr.getJSONObject(i)
                val cur = pg.optJSONObject("properties")?.optJSONObject(P_TYPE)?.optJSONObject("select")?.optString("name", "") ?: ""
                if (cur == typeName(type)) continue
                val p = JSONObject().put(P_TYPE, JSONObject().put("select", JSONObject().put("name", typeName(type))))
                call(token, "PATCH", "/pages/${dbPath(pg.getString("id"))}", JSONObject().put("properties", p))
                n++
                Thread.sleep(340)
            }
            cursor = if (res.optBoolean("has_more", false)) res.optString("next_cursor", "") else null
            if (cursor != null && cursor.isEmpty()) cursor = null
        } while (cursor != null)
        return n
    }

    fun fetchKinds(token: String, db: String): List<String> {
        val res = call(token, "GET", "/databases/${dbPath(db)}")
        val opts = res.optJSONObject("properties")?.optJSONObject(P_KIND)?.optJSONObject("select")?.optJSONArray("options")
            ?: return emptyList()
        return (0 until opts.length()).map { opts.getJSONObject(it).optString("name", "") }.filter { it.isNotEmpty() }
    }
}

/** 월 단위 불러오기 + 캐시 저장 + 위젯 갱신 */
object Repo {
    private val main = Handler(Looper.getMainLooper())

    fun fetchSync(ctx: Context, ym: YearMonth): List<Ev> {
        val tok = Store.token(ctx)
        if (tok.isEmpty()) throw NotionError("설정(⚙)에서 노션 토큰을 입력하세요")
        if (Store.db(ctx).isEmpty()) throw NotionError("설정(⋯)에서 노션 일정 DB 주소를 입력하세요")
        val from = ym.atDay(1).minusDays(35).toString()
        val to = ym.atEndOfMonth().plusDays(7).toString()
        val list = Notion.query(tok, Store.db(ctx), from, to)
        // 노션에 적힌 "분류"로 이 폰의 그룹 분류를 맞춘다 (앱을 다시 깔아도 복원)
        for (e in list) if (e.kind.isNotEmpty() && e.type.isNotEmpty() && Store.groupType(ctx, e.kind) != e.type) Store.setGroupType(ctx, e.kind, e.type)
        Store.saveCache(ctx, ym, list)
        // D-day: 전용 조회 + 이번에 받은 일정 중 D-day 체크된 것을 합친다 (한쪽이 실패해도 보이게)
        val today = java.time.LocalDate.now().toString()
        val fromList = list.filter { it.dday && it.start.substring(0, 10) >= today }
        var q: List<Ev> = emptyList()
        var ddErr = ""
        try { q = Notion.queryDday(tok, Store.db(ctx)) } catch (e: Exception) { ddErr = e.message ?: "오류" }
        Store.saveDdays(ctx, (q + fromList).distinctBy { it.id }.sortedBy { it.start })
        Store.setDdayErr(ctx, ddErr)
        return list
    }

    fun loadAsync(ctx: Context, ym: YearMonth, onOk: (List<Ev>) -> Unit, onErr: (String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            try {
                val l = fetchSync(app, ym)
                WidgetUpdater.render(app)
                main.post { onOk(l) }
            } catch (e: Exception) {
                main.post { onErr(e.message ?: "오류") }
            }
        }.start()
    }

    fun refreshKinds(ctx: Context, done: (() -> Unit)? = null) {
        val app = ctx.applicationContext
        if (Store.token(app).isEmpty()) return
        Thread {
            try {
                val k = Notion.fetchKinds(Store.token(app), Store.db(app))
                if (k.isNotEmpty()) Store.saveKinds(app, k)
            } catch (e: Exception) {
                // 종류 목록은 기본값으로 대체
            }
            if (done != null) android.os.Handler(android.os.Looper.getMainLooper()).post { done() }
        }.start()
    }
}
