package com.example.domain.parser

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.safety.Safelist

object HtmlSanitizer {

  private val emailSafelist: Safelist =
    Safelist.relaxed()
      .addTags("div", "span", "hr", "center", "section", "header", "footer")
      .addAttributes(":all", "class", "align", "title")
      .addAttributes("table", "border", "cellpadding", "cellspacing", "width")
      .addAttributes("td", "colspan", "rowspan", "valign", "width")
      .addAttributes("th", "colspan", "rowspan", "valign", "width")
      .addAttributes("img", "src", "alt", "width", "height")
      .addAttributes("a", "href", "target", "rel")
      .addProtocols("a", "href", "https")
      .addProtocols("img", "src", "https")

  fun sanitize(rawHtml: String): String {
    if (rawHtml.isBlank()) return ""

    val outputSettings = Document.OutputSettings().prettyPrint(false)
    val doc = Jsoup.parseBodyFragment(rawHtml)
    doc.select("script, iframe, object, embed, applet, form, input, button, svg, math, base, meta, link, style")
      .remove()

    // Strip any non-HTTPS hrefs (including mailto:, http:, javascript:, content:, file:)
    // before the JSoup safelist pass so HTML sanitization matches UrlValidator policy.
    doc.select("a[href]").forEach { element ->
      val lower = element.attr("href").trim().lowercase()
      if (!lower.startsWith("https://")) {
        element.removeAttr("href")
      }
    }

    val cleaned = Jsoup.clean(doc.body().html(), "", emailSafelist, outputSettings)

    val finalDoc = Jsoup.parseBodyFragment(cleaned)
    finalDoc.select("a").forEach { element ->
      if (!element.hasAttr("href") || element.attr("href").isBlank()) {
        element.attr("href", "#blocked")
      }
    }
    return finalDoc.body().html().trim()
  }

  fun wrapForSafeWebView(sanitizedHtml: String, darkTheme: Boolean): String {
    val bgColor = if (darkTheme) "#111521" else "#FFFFFF"
    val textColor = if (darkTheme) "#F4F6FC" else "#0D1322"
    val secondaryText = if (darkTheme) "#929BAD" else "#5A657B"
    val linkColor = if (darkTheme) "#287BFF" else "#1E6DF2"
    val borderColor = if (darkTheme) "#252D3D" else "#DCE3F0"
    val cardBg = if (darkTheme) "#171D2B" else "#EEF2F9"

    return """
      <!DOCTYPE html>
      <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0" />
          <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src https:; font-src 'self';" />
          <style>
            * { box-sizing: border-box; max-width: 100%; }
            html, body {
              margin: 0;
              padding: 0;
              background-color: $bgColor;
              color: $textColor;
              font-family: -apple-system, Roboto, sans-serif;
              font-size: 15px;
              line-height: 1.65;
              overflow-wrap: anywhere;
              word-wrap: break-word;
            }
            body { padding: 18px; }
            p, ul, ol { margin: 0 0 12px 0; }
            h1, h2, h3, h4 {
              color: $textColor;
              line-height: 1.3;
              margin: 14px 0 8px 0;
            }
            a { color: $linkColor; font-weight: 600; text-decoration: underline; }
            blockquote {
              margin: 12px 0;
              padding: 8px 14px;
              border-left: 3px solid $linkColor;
              background-color: $cardBg;
              color: $secondaryText;
              border-radius: 0 8px 8px 0;
            }
            .code-box, pre, code {
              background-color: $cardBg;
              border: 1px solid $borderColor;
              border-radius: 8px;
              padding: 6px 10px;
              font-family: monospace;
              font-size: 13px;
              overflow-x: auto;
            }
            pre { padding: 12px; white-space: pre-wrap; }
            table {
              border-collapse: collapse;
              display: block;
              width: 100%;
              overflow-x: auto;
            }
            td, th { padding: 6px 8px; vertical-align: top; }
            img {
              display: block;
              max-width: 100%;
              height: auto;
              border-radius: 8px;
              margin: 8px 0;
            }
            hr { border: none; border-top: 1px solid $borderColor; margin: 18px 0; }
          </style>
        </head>
        <body>
          $sanitizedHtml
        </body>
      </html>
    """.trimIndent()
  }
}
