package com.eric.zradio.diag

private val streamUrl = Regex("""(?i)https?://\S+""")

internal fun redactDiagnostic(text: String): String = streamUrl.replace(text, "[URL]")
