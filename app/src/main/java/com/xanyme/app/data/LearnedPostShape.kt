package com.xanyme.app.data

import com.google.gson.JsonParser

// ============================================================
// LearnedPostShape — guarded POST shape recorder
// Owns: exact-origin pull-only recorder script, shape
// validation (secrets/opaque refused), placeholder
// parameterization by lineage, encode/decode, replay
// body building. Pure except the script string.
// Must never break: no JS bridge, raw bodies never
// persist, secret fields refuse the whole shape,
// replay target host must match the captured host,
// one fresh replay proves or the leg stays honest.
// ============================================================

/** One recorded POST shape, safe to persist. */
data class LearnedPostShape(
    val leg: String,
    val url: String,
    // JSON body template with {query}/{id}/{slug}/
    // {ep}/{server} placeholders and short plain
    // literals only. "" = unreplayable evidence.
    val bodyTemplate: String,
    val contentType: String = "application/json"
) {
    val replayable: Boolean
        get() = bodyTemplate.isNotBlank()

    /** Persisted one-line encoding. */
    fun encode(): String = listOf(
        leg, url, contentType, bodyTemplate
    ).joinToString("\t") {
        java.net.URLEncoder.encode(it, "UTF-8")
    }

    companion object {
        fun decode(line: String): LearnedPostShape? {
            val parts = line.split('\t')
            if (parts.size != 4) return null
            fun dec(v: String) = runCatching {
                java.net.URLDecoder.decode(v, "UTF-8")
            }.getOrDefault("")
            val shape = LearnedPostShape(
                dec(parts[0]), dec(parts[1]),
                dec(parts[3]), dec(parts[2])
            )
            return shape.takeIf {
                it.leg in LEARNED_LEG_ORDER &&
                    it.url.startsWith("https://") &&
                    !learnedUrlLooksSigned(it.url)
            }
        }
    }
}

private val SECRET_FIELD_RX = Regex(
    "(?i)(password|passwd|token|secret|auth|" +
        "authorization|cookie|session|csrf|xsrf|" +
        "api[_-]?key|signature|nonce|otp|pin)"
)

/** True when a field name must refuse the shape. */
fun learnedPostFieldIsSecret(name: String): Boolean =
    SECRET_FIELD_RX.containsMatchIn(name)

/** Short plain literal safe to keep/replay. */
fun learnedPostLiteralSafe(value: String): Boolean =
    value.length in 1..40 &&
        value.all {
            it.isLetterOrDigit() ||
                it in " _-./:"
        } &&
        !value.contains("://")

/**
 * Recorder script: installs only when the page
 * origin equals [origin] exactly, wraps fetch/XHR
 * preserving behaviour, buffers capped redacted
 * shapes in page memory. Secret keys and long/
 * opaque values are refused AT RECORD TIME in
 * the page; Kotlin re-validates everything pulled.
 * No bridge: the page gets no handle into the app.
 */
fun learnedPostRecorderScript(origin: String): String {
    val cleanOrigin = origin.replace("'", "")
        .replace("\\", "").take(120)
    return """
(function(){try{
if(window.__xanymePostRec)return 'already';
if(location.origin!=='$cleanOrigin')return 'origin';
window.__xanymePostRec=[];
var secret=/(password|passwd|token|secret|auth|authorization|cookie|session|csrf|xsrf|api[_-]?key|signature|nonce|otp)/i;
function clean(v,d){
  if(d>5)return null;
  if(v===null||typeof v==='boolean')return v;
  if(typeof v==='number')return v;
  if(typeof v==='string'){
    if(v.length>40)return {'__type':'string'};
    if(!/^[A-Za-z0-9 _\-./:]+${'$'}/.test(v))
      return {'__type':'string'};
    if(v.indexOf('://')>=0)
      return {'__type':'string'};
    return v;
  }
  if(Array.isArray(v)){
    return v.slice(0,8).map(function(x){
      return clean(x,d+1);});
  }
  if(typeof v==='object'){
    var out={};
    for(var k in v){
      if(secret.test(k))return {'__secret':k};
      out[k]=clean(v[k],d+1);
      if(out[k]&&out[k].__secret)return out[k];
    }
    return out;
  }
  return {'__type':typeof v};
}
function note(url,body,ct){
  try{
    var u=new URL(url,location.href);
    if(u.origin!==location.origin)return;
    if(window.__xanymePostRec.length>=24)return;
    var parsed=null;
    if(typeof body==='string'&&body.length<=16384){
      try{parsed=JSON.parse(body);}catch(e){
        var form={};
        body.split('&').forEach(function(p){
          var kv=p.split('=');
          if(kv.length===2)form[
            decodeURIComponent(kv[0])]=
            decodeURIComponent(kv[1]);});
        parsed=form;
      }
    }
    if(!parsed||typeof parsed!=='object')return;
    var shaped=clean(parsed,0);
    if(!shaped||shaped.__secret)return;
    window.__xanymePostRec.push({
      url:u.origin+u.pathname,
      ct:(ct||'application/json').split(';')[0],
      body:shaped,
      page:location.pathname
    });
  }catch(e){}
}
var ofetch=window.fetch;
if(ofetch){
  window.fetch=function(input,init){
    try{
      var url=(typeof input==='string')?input:
        (input&&input.url);
      var method=((init&&init.method)||
        (input&&input.method)||'GET')
        .toUpperCase();
      if(method==='POST'&&init&&init.body){
        var ct='';
        try{ct=(init.headers&&
          (init.headers['Content-Type']||
           init.headers['content-type']))||'';}
        catch(e){}
        note(url,init.body,ct);
      }
    }catch(e){}
    return ofetch.apply(this,arguments);
  };
}
var oopen=XMLHttpRequest.prototype.open;
var osend=XMLHttpRequest.prototype.send;
XMLHttpRequest.prototype.open=function(m,u){
  this.__xm=m;this.__xu=u;
  return oopen.apply(this,arguments);
};
XMLHttpRequest.prototype.send=function(body){
  try{
    if((this.__xm||'').toUpperCase()==='POST'){
      note(this.__xu,body,'application/json');
    }
  }catch(e){}
  return osend.apply(this,arguments);
};
return 'installed';
}catch(e){return 'err';}})()
""".trim()
}

/** Pull script: read the capped buffer once. */
const val LEARNED_POST_PULL_SCRIPT: String =
    "(function(){try{return JSON.stringify(" +
        "window.__xanymePostRec||[]);}catch(e){" +
        "return '[]';}})()"

/**
 * Validate pulled recorder output (untrusted page
 * data) into persistable shapes. [origin] must
 * match every URL exactly; [lineage] maps exact
 * captured values to placeholders ({query} etc.)
 * — a value becomes a placeholder only on exact
 * lineage match, never by guessing. Secret or
 * opaque content refuses that shape; a shape
 * with type-only fields is kept as evidence with
 * an empty (unreplayable) template.
 */
fun parseLearnedPostShapes(
    pulledJson: String,
    origin: String,
    lineage: Map<String, String>
): List<LearnedPostShape> {
    if (pulledJson.length > 200_000) {
        return emptyList()
    }
    val root = runCatching {
        JsonParser.parseString(pulledJson)
    }.getOrNull() ?: return emptyList()
    if (!root.isJsonArray) return emptyList()
    val out = LinkedHashMap<String, LearnedPostShape>()
    for (entry in root.asJsonArray.take(24)) {
        if (!entry.isJsonObject) continue
        val obj = entry.asJsonObject
        val url = obj.get("url")?.takeIf {
            it.isJsonPrimitive
        }?.asString.orEmpty()
        val uri = runCatching {
            java.net.URI(url)
        }.getOrNull() ?: continue
        val entryOrigin = uri.scheme + "://" +
            uri.host.orEmpty().lowercase()
        if (uri.scheme != "https" ||
            entryOrigin != origin.lowercase() ||
            UnlockHostMarker
                .isPrivateOrLoopbackHost(
                    uri.host.orEmpty()
                ) ||
            learnedUrlLooksSigned(url)
        ) {
            continue
        }
        val page = obj.get("page")?.takeIf {
            it.isJsonPrimitive
        }?.asString.orEmpty()
        val leg = learnedPostLeg(
            learnedPhaseFromUrl(
                origin + page
            ),
            url
        ).let { if (it == "resolve") "stream" else it }
        if (leg !in LEARNED_LEG_ORDER) continue
        val body = obj.get("body") ?: continue
        var refused = false
        var typeOnly = false
        fun walk(
            el: com.google.gson.JsonElement,
            depth: Int
        ): com.google.gson.JsonElement? {
            if (depth > 5 || refused) return null
            return when {
                el.isJsonObject -> {
                    val o = el.asJsonObject
                    if (o.has("__secret")) {
                        refused = true
                        return null
                    }
                    if (o.has("__type")) {
                        typeOnly = true
                        return o
                    }
                    val copy =
                        com.google.gson.JsonObject()
                    for ((key, value) in
                        o.entrySet()) {
                        if (learnedPostFieldIsSecret(
                                key
                            )
                        ) {
                            refused = true
                            return null
                        }
                        val walked =
                            walk(value, depth + 1)
                                ?: return null
                        copy.add(key, walked)
                    }
                    copy
                }
                el.isJsonArray -> {
                    val arr =
                        com.google.gson.JsonArray()
                    for (item in
                        el.asJsonArray.take(8)) {
                        arr.add(
                            walk(item, depth + 1)
                                ?: return null
                        )
                    }
                    arr
                }
                el.isJsonPrimitive -> {
                    val prim = el.asJsonPrimitive
                    when {
                        prim.isString -> {
                            val v = prim.asString
                            val placeholder =
                                lineage[v]
                            when {
                                placeholder != null ->
                                    com.google.gson
                                        .JsonPrimitive(
                                            placeholder
                                        )
                                learnedPostLiteralSafe(
                                    v
                                ) -> prim
                                else -> {
                                    typeOnly = true
                                    com.google.gson
                                        .JsonObject()
                                        .apply {
                                            addProperty(
                                                "__type",
                                                "string"
                                            )
                                        }
                                }
                            }
                        }
                        prim.isNumber ||
                            prim.isBoolean -> prim
                        else -> {
                            refused = true
                            null
                        }
                    }
                }
                el.isJsonNull -> el
                else -> {
                    refused = true
                    null
                }
            }
        }
        val shaped = walk(body, 0)
        if (refused || shaped == null) continue
        val ct = obj.get("ct")?.takeIf {
            it.isJsonPrimitive
        }?.asString.orEmpty().lowercase()
        val shape = LearnedPostShape(
            leg = leg,
            url = url,
            bodyTemplate = if (typeOnly) {
                ""
            } else {
                shaped.toString()
            },
            contentType = if (
                ct.contains("form")
            ) {
                "application/x-www-form-urlencoded"
            } else {
                "application/json"
            }
        )
        out.putIfAbsent(
            shape.leg + "|" + shape.url + "|" +
                shape.bodyTemplate,
            shape
        )
    }
    return out.values.toList().take(12)
}

/**
 * Build a fresh replay body: placeholders filled
 * from exact values, everything else literal.
 * Null when a placeholder has no value or the
 * template carries type-only/secret content.
 */
fun learnedPostReplayBody(
    shape: LearnedPostShape,
    values: Map<String, String>
): String? {
    if (!shape.replayable) return null
    var body = shape.bodyTemplate
    for (name in listOf(
        "query", "id", "slug", "ep", "server"
    )) {
        val token = "{$name}"
        if (token in body) {
            val value = values[name]
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val escaped = value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
            body = body.replace(token, escaped)
        }
    }
    if ("{" in body.replace(
            Regex("\"[^\"]*\""), ""
        ).replace(Regex("[{}]"), "")
    ) {
        // Leftover placeholder-shaped token.
        if (Regex("\\{[a-z]+\\}").containsMatchIn(body)) {
            return null
        }
    }
    if (SECRET_FIELD_RX.containsMatchIn(body)) {
        return null
    }
    return body
}
