package com.doctruyen.data.remote

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

object AdBlocker {

    private val AD_DOMAINS = hashSetOf(
        // Global ad networks & trackers
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "adservice.google.com.vn", "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com", "partner.googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "googletagservices.com", "ampproject.org",
        "facebook.net", "connect.facebook.net", "an.facebook.com",
        "taboola.com", "outbrain.com", "mgid.com", "revcontent.com",
        "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com",
        "openx.net", "adnxs.com", "appnexus.com", "casalemedia.com",
        "smartadserver.com", "adform.net", "bidswitch.net", "yieldmo.com",
        "sharethrough.com", "indexexchange.com", "triplelift.com", "mediavine.com",
        "adthrive.com", "ezoic.net", "cloudflareinsights.com",
        // Popups, popunders & aggressive mobile ads
        "popads.net", "popcash.net", "propellerads.com", "propu.sh",
        "adsterra.com", "highperformanceformat.com", "profitabledisplaynetwork.com",
        "exoclick.com", "trafficstars.com", "juicyads.com", "ero-advertising.com",
        "hilltopads.net", "clickadu.com", "ad-maven.com", "admaven.com",
        "onclickalgo.com", "onclkds.com", "pushame.com", "notifpush.com",
        "monetag.com", "al5sm.com", "a-ads.com", "coinzilla.com",
        "mc.yandex.ru", "yandex.ru", "hotjar.com", "scorecardresearch.com",
        "quantserve.com", "moatads.com", "adsafeprotected.com",
        // Vietnamese ad networks & shortlinks
        "admicro.vn", "vcmedia.vn", "soha.vn", "eclick.vn", "ants.vn",
        "polyad.net", "novanet.vn", "ambient-platform.com", "yomedia.vn",
        "adtima.vn", "urekamedia.vn", "blueseed.tv", "adflex.vn",
        "accesstrade.vn", "masoffer.com", "ouo.io", "ouo.press",
        "link1s.com", "megaurl.in", "123link.pw", "adf.ly", "linkvertise.com"
    )

    private val AD_URL_KEYWORDS = listOf(
        "/pagead/", "/ads/", "/adserver", "/adunit", "/adframe",
        "popunder", "popup_ad", "show_ads", "adsbygoogle", "banner_ad",
        "doubleclick", "googlesyndication", "adsterra", "propeller",
        "vast.xml", "vpaid", "prebid", "/gtag/js", "fbevents.js"
    )

    private val BLOCKED_SCHEMES = setOf(
        "intent", "market", "tel", "sms", "mailto", "whatsapp", "tg", "fb", "zalo"
    )

    fun isBlockedScheme(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT).trim()
        val colonIdx = lower.indexOf(':')
        if (colonIdx <= 0) return false
        val scheme = lower.substring(0, colonIdx)
        return scheme in BLOCKED_SCHEMES
    }

    fun isAdUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return isBlockedScheme(lower)
        }

        val host = try {
            Uri.parse(lower).host ?: ""
        } catch (_: Exception) {
            ""
        }

        if (host.isNotEmpty()) {
            var current = host
            while (current.isNotEmpty()) {
                if (current in AD_DOMAINS) return true
                val dotIdx = current.indexOf('.')
                if (dotIdx == -1) break
                current = current.substring(dotIdx + 1)
            }
            if (host.startsWith("ads.") || host.startsWith("ad.") ||
                host.startsWith("adservice.") || host.startsWith("trk.") ||
                host.startsWith("track.") || host.startsWith("pixel.")
            ) {
                return true
            }
        }

        return AD_URL_KEYWORDS.any { lower.contains(it) }
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            200,
            "OK",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    const val COSMETIC_FILTER_JS = """
        (function() {
            if (!window.__docTruyenAdBlockInstalled) {
                window.__docTruyenAdBlockInstalled = true;
                window.open = function() { return null; };
                window.alert = function() {};
            }
            var styleId = 'doctruyen-adblock-style';
            if (!document.getElementById(styleId)) {
                var style = document.createElement('style');
                style.id = styleId;
                style.innerHTML = [
                    'ins.adsbygoogle, .adsbygoogle, [id^="google_ads"], [id*="ad_unit"],',
                    '[id*="ad-banner"], [class*="ad-banner"], [class*="ads-box"], [class*="ads-container"],',
                    '[class*="quangcao"], [id*="quangcao"], [class*="banner-ad"], [id*="banner-ad"],',
                    '.ads, .ad-box, .ad-wrapper, .sticky-ad, .float-ad, .popup-ad, #popup-ad,',
                    'div[style*="z-index: 99999"], div[style*="z-index:99999"],',
                    'iframe[src*="ads"], iframe[src*="doubleclick"], iframe[src*="googlesyndication"],',
                    'iframe[src*="adsterra"], iframe[src*="mgid"], iframe[src*="taboola"]',
                    '{ display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important; pointer-events: none !important; }'
                ].join(' ');
                (document.head || document.documentElement).appendChild(style);
            }
            var selectors = 'ins.adsbygoogle, iframe[src*="ads"], iframe[src*="doubleclick"], .ads, [class*="quangcao"], [id*="quangcao"], .sticky-ad, .float-ad';
            document.querySelectorAll(selectors).forEach(function(el) {
                if (el && el.parentNode && !el.closest('#chapter-c, .chapter-c, #vungdoc, .reading-content')) {
                    el.remove();
                }
            });
        })();
    """
}
