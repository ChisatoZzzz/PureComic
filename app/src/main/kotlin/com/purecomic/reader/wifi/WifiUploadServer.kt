package com.purecomic.reader.wifi

import fi.iki.elonen.NanoHTTPD
import java.io.File
import kotlinx.coroutines.runBlocking

data class UploadedComicNotice(
    val title: String,
    val chapterCount: Int,
)

/**
 * Lightweight NanoHTTPD LAN server serving a Chinese drag-and-drop ZIP/CBZ upload page.
 * Handles uploaded temp files synchronously before `serve()` returns since NanoHTTPD cleans them up right after.
 */
class WifiUploadServer(
    port: Int,
    private val onArchiveUploaded: suspend (tempFile: File, fileName: String) -> UploadedComicNotice,
) : NanoHTTPD(port) {

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        return when {
            session.method == Method.GET && (uri == "/" || uri == "/index.html") ->
                newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", UPLOAD_HTML)

            session.method == Method.POST && uri == "/upload" -> handleUpload(session)

            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }
    }

    private fun handleUpload(session: IHTTPSession): Response {
        val files = HashMap<String, String>()
        return try {
            session.parseBody(files)
            val tempPath = files["file"]
                ?: return jsonError(Response.Status.BAD_REQUEST, "未接收到上传文件")
            val originalName = session.parameters["file"]?.firstOrNull().orEmpty().ifBlank { "uploaded.zip" }
            if (!originalName.endsWith(".zip", ignoreCase = true) && !originalName.endsWith(".cbz", ignoreCase = true)) {
                return jsonError(Response.Status.BAD_REQUEST, "仅支持上传 .zip 或 .cbz 压缩包")
            }
            val notice = runBlocking {
                onArchiveUploaded(File(tempPath), originalName)
            }
            val escapedTitle = escapeJson(notice.title)
            newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                """{"ok":true,"title":"$escapedTitle","chapters":${notice.chapterCount}}""",
            )
        } catch (e: SecurityException) {
            jsonError(Response.Status.BAD_REQUEST, "安全校验失败：检测到非法压缩包路径")
        } catch (e: Exception) {
            jsonError(Response.Status.INTERNAL_ERROR, e.message ?: "导入失败")
        }
    }

    private fun jsonError(status: Response.Status, message: String): Response =
        newFixedLengthResponse(
            status,
            "application/json; charset=utf-8",
            """{"ok":false,"error":"${escapeJson(message)}"}""",
        )

    private fun escapeJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ")

    companion object {
        private val UPLOAD_HTML = """
            <!doctype html>
            <html lang="zh-CN">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>PureComic Wi-Fi 传书</title>
              <style>
                body{font-family:system-ui,-apple-system,sans-serif;max-width:560px;margin:40px auto;padding:0 16px;background:#f7f7fa;color:#222}
                .card{background:#fff;border-radius:16px;padding:24px;box-shadow:0 4px 20px rgba(0,0,0,.06)}
                #drop{border:2px dashed #5b6ef5;border-radius:12px;padding:36px 16px;text-align:center;cursor:pointer;margin:16px 0;background:#f2f4ff}
                #drop.hover{background:#e5e9ff}
                button{background:#5b6ef5;color:#fff;border:0;border-radius:8px;padding:10px 18px;font-size:15px;cursor:pointer}
                #log{margin-top:16px;font-size:14px;line-height:1.6}
                .ok{color:#1b7f46}.err{color:#c62828}
              </style>
            </head>
            <body>
              <div class="card">
                <h2>PureComic Wi-Fi 传书</h2>
                <p>将 <b>.zip</b> 或 <b>.cbz</b> 漫画包拖入下方区域，或点击选择文件上传到手机书架。</p>
                <div id="drop">拖拽文件到此处，或点击选择<br/><input id="file" type="file" accept=".zip,.cbz" multiple style="margin-top:12px"/></div>
                <div id="log"></div>
              </div>
              <script>
                const drop=document.getElementById('drop'), input=document.getElementById('file'), log=document.getElementById('log');
                function addLog(text,cls){const d=document.createElement('div');d.className=cls||'';d.textContent=text;log.prepend(d);}
                async function uploadFiles(list){
                  for(const f of list){
                    addLog('正在上传：'+f.name+' ...');
                    const fd=new FormData(); fd.append('file', f, f.name);
                    try{
                      const r=await fetch('/upload',{method:'POST',body:fd});
                      const j=await r.json();
                      if(j.ok) addLog('导入成功：'+j.title+'（'+j.chapters+' 章）','ok');
                      else addLog('导入失败：'+(j.error||'未知错误'),'err');
                    }catch(e){addLog('网络错误：'+e.message,'err');}
                  }
                }
                drop.addEventListener('dragover',e=>{e.preventDefault();drop.classList.add('hover');});
                drop.addEventListener('dragleave',()=>drop.classList.remove('hover'));
                drop.addEventListener('drop',e=>{e.preventDefault();drop.classList.remove('hover');uploadFiles(e.dataTransfer.files);});
                input.addEventListener('change',e=>{uploadFiles(e.target.files);input.value='';});
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
