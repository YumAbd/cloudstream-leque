#!/usr/bin/env python3
"""CloudXtream 5.0.28: clearer problem reports from the player.

A report came in as "Lain-lain" (Something else) with nothing else; its player line showed a video
track but no audio track, so the problem was most likely "no sound", which was not in the list.
- New reason "No sound" / "Tiada bunyi".
- "Something else" asks for a short description (the Send button waits until something is typed);
  the report then reads "Lain-lain: <text>".
- The player line says "Audio: none" when a video plays without an audio track, and the report
  carries the phone's media volume (a muted phone looks the same as a silent video).
"""
from pathlib import Path
import sys

ROOT = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path("upstream").resolve()
files = {}


def read(path):
    return files[path] if path in files else (ROOT / path).read_text(encoding="utf8")


def patch(path, before, after):
    current = read(path)
    if current.count(before) != 1:
        sys.exit("FAIL: 5.0.28 report anchor count=" + str(current.count(before)) + " in " + path + ": " + before[:70])
    files[path] = current.replace(before, after, 1)


# ---------------------------------------------------------------- texts
for path, else_item, sound, extra in (
    ("app/src/main/res/values/strings.xml", "<item>Something else</item>", "<item>No sound</item>",
     ('Describe the problem', 'For example: the picture freezes at minute 20', 'Send')),
    ("app/src/main/res/values-b+ms/strings.xml", "<item>Lain-lain</item>", "<item>Tiada bunyi</item>",
     ('Terangkan masalah', 'Contoh: gambar tersekat pada minit ke-20', 'Hantar')),
):
    patch(path, else_item + "</string-array>", sound + else_item + "</string-array>\n"
          + '    <string name="cx_report_describe">' + extra[0] + '</string>\n'
          + '    <string name="cx_report_describe_hint">' + extra[1] + '</string>\n'
          + '    <string name="cx_report_send">' + extra[2] + '</string>')

# ---------------------------------------------------------------- dialog
p = "app/src/main/java/com/lagradost/cloudstream3/ui/player/GeneratorPlayer.kt"
patch(p, """            .setItems(reasons) { _, which ->
                val title = getPlayerVideoTitle()""", """            .setItems(reasons) { _, which -> cxReasonThen(ctx, reasons, which) { reasonText ->
                val title = getPlayerVideoTitle()""")
patch(p, """                    val sent = com.lagradost.cloudstream3.activation.CxWorkerActivation.reportProblem(
                        appContext, title, source, reasons[which], com.lagradost.cloudstream3.BuildConfig.VERSION_NAME, diag = diag
                    )
                    activity?.runOnUiThread {
                        showToast(if (sent) R.string.cx_report_sent else R.string.cx_report_failed, Toast.LENGTH_LONG)
                    }
                }
            }
            .show()""", """                    val sent = com.lagradost.cloudstream3.activation.CxWorkerActivation.reportProblem(
                        appContext, title, source, reasonText, com.lagradost.cloudstream3.BuildConfig.VERSION_NAME, diag = diag
                    )
                    activity?.runOnUiThread {
                        showToast(if (sent) R.string.cx_report_sent else R.string.cx_report_failed, Toast.LENGTH_LONG)
                    }
                }
            } }
            .show()""")
# "Audio: none" and the media volume on the player line.
patch(p, """                    (audio?.let { a -> " | Audio: " + (a.sampleMimeType?.substringAfter('/') ?: "?") + (a.channelCount?.let { c -> " " + c + "ch" } ?: "") } ?: "")""",
      """                    (audio?.let { a -> " | Audio: " + (a.sampleMimeType?.substringAfter('/') ?: "?") + (a.channelCount?.let { c -> " " + c + "ch" } ?: "") }
                        ?: if (video != null) " | Audio: none" else "") +
                    (runCatching {
                        val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
                        val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                        if (max > 0) " | Volume: " + (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / max) + "%" else ""
                    }.getOrDefault(""))""")
patch(p, """    private fun cxShowReport(ctx: android.content.Context) {""", """    /** The last reason ("Something else") asks what happened first; the others are sent as they are. */
    private fun cxReasonThen(ctx: android.content.Context, reasons: Array<String>, which: Int, send: (String) -> Unit) {
        if (which != reasons.size - 1) { send(reasons[which]); return }
        val input = android.widget.EditText(ctx).apply {
            hint = ctx.getString(R.string.cx_report_describe_hint)
            minLines = 2; maxLines = 5
            filters = arrayOf(android.text.InputFilter.LengthFilter(300))
        }
        val box = android.widget.FrameLayout(ctx).apply {
            val pad = (20 * ctx.resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0); addView(input)
        }
        val dialog = androidx.appcompat.app.AlertDialog.Builder(ctx, R.style.AlertDialogCustom)
            .setTitle(R.string.cx_report_describe)
            .setView(box)
            .setPositiveButton(R.string.cx_report_send) { _, _ -> send(reasons[which] + ": " + input.text.toString().trim()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        val ok = dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
        ok?.isEnabled = false
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { ok?.isEnabled = !s.isNullOrBlank() }
        })
        input.requestFocus()
    }

    private fun cxShowReport(ctx: android.content.Context) {""")

for path, source in files.items():
    (ROOT / path).write_text(source, encoding="utf8")
print("PASS: 5.0.28 report detail", len(files), "files")
