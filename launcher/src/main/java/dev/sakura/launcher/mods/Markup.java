package dev.sakura.launcher.mods;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns mod descriptions into simple HTML for Swing's HTML 3.2 renderer. Images, scripts, styles,
 * iframes and event attributes are removed, so the details pane never loads anything remote.
 */
final class Markup {
	private static final Pattern IMAGE_MD = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)");
	private static final Pattern LINK_MD = Pattern.compile("\\[([^\\]]*)]\\((https?://[^)\\s]+)[^)]*\\)");
	private static final Pattern EMPTY_LINK = Pattern.compile("(?i)<a\\b[^>]*>\\s*</a>");
	private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*|__(.+?)__");
	private static final Pattern ITALIC = Pattern.compile("(?<![*\\w])\\*(?!\\s)(.+?)(?<!\\s)\\*(?!\\*)");
	private static final Pattern CODE = Pattern.compile("`([^`]+)`");

	private Markup() {}

	static String markdownToHtml(String md) {
		if (md == null) return "";
		String s = md.replace("\r\n", "\n");
		s = IMAGE_MD.matcher(s).replaceAll("");
		StringBuilder out = new StringBuilder();
		boolean inList = false, inCode = false;
		StringBuilder para = new StringBuilder();
		for (String raw : s.split("\n", -1)) {
			String line = raw.stripTrailing();
			if (line.trim().startsWith("```")) {
				flush(out, para);
				if (inList) { out.append("</ul>"); inList = false; }
				out.append(inCode ? "</pre>" : "<pre>");
				inCode = !inCode;
				continue;
			}
			if (inCode) {
				out.append(escape(line)).append('\n');
				continue;
			}
			String t = line.trim();
			if (t.isEmpty()) {
				flush(out, para);
				if (inList) { out.append("</ul>"); inList = false; }
				continue;
			}
			if (t.matches("^#{1,6}\\s.*")) {
				flush(out, para);
				if (inList) { out.append("</ul>"); inList = false; }
				int level = Math.min(4, t.indexOf(' ') + 1);
				out.append("<h").append(level).append('>').append(inline(t.substring(t.indexOf(' ') + 1))).append("</h").append(level).append('>');
				continue;
			}
			if (t.matches("^(-{3,}|\\*{3,}|_{3,})$")) {
				flush(out, para);
				out.append("<hr>");
				continue;
			}
			if (t.matches("^([-*+]|\\d+\\.)\\s+.*")) {
				flush(out, para);
				if (!inList) { out.append("<ul>"); inList = true; }
				out.append("<li>").append(inline(t.replaceFirst("^([-*+]|\\d+\\.)\\s+", ""))).append("</li>");
				continue;
			}
			if (para.length() > 0) para.append(' ');
			para.append(inline(t));
		}
		flush(out, para);
		if (inList) out.append("</ul>");
		if (inCode) out.append("</pre>");
		return sanitize(out.toString());
	}

	private static void flush(StringBuilder out, StringBuilder para) {
		if (para.length() == 0) return;
		out.append("<p>").append(para).append("</p>");
		para.setLength(0);
	}

	private static String inline(String s) {
		s = LINK_MD.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<a href=\"" + m.group(2) + "\">" + m.group(1) + "</a>"));
		s = BOLD.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<b>" + (m.group(1) != null ? m.group(1) : m.group(2)) + "</b>"));
		s = ITALIC.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<i>" + m.group(1) + "</i>"));
		s = CODE.matcher(s).replaceAll(m -> Matcher.quoteReplacement("<code>" + escape(m.group(1)) + "</code>"));
		return s;
	}

	/** Strips active or remote content from HTML (descriptions mix markdown and raw HTML). */
	static String sanitize(String html) {
		if (html == null) return "";
		String s = html;
		s = s.replaceAll("(?is)<(script|style|iframe|object|embed|video|audio|svg|form)\\b.*?</\\1\\s*>", "");
		s = s.replaceAll("(?is)<(script|style|iframe|object|embed|video|audio|source|svg|input|button|link|meta|base)\\b[^>]*>", "");
		s = s.replaceAll("(?is)<img\\b[^>]*>", "");
		s = s.replaceAll("(?i)\\son\\w+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", "");
		s = s.replaceAll("(?i)\\s(style|class|width|height|align)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", "");
		s = s.replaceAll("(?i)href\\s*=\\s*([\"'])\\s*(javascript|data|file):[^\"']*\\1", "href=\"#\"");
		s = EMPTY_LINK.matcher(s).replaceAll("");
		return s;
	}

	private static String escape(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
