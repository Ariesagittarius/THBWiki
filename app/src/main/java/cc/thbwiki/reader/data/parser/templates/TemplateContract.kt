package cc.thbwiki.reader.data.parser.templates

import org.jsoup.nodes.Element

/**
 * Single source of truth for THBWiki lightweight semantic HTML contracts (`template-*` CSS classes
 * and `data-thb-*` machine-readable metadata attributes).
 *
 * Parsers evaluate contracts in **Pass 1 (deterministic, zero heuristics)** and cleanly fall back
 * to **Pass 2 (legacy DOM / Chinese header / layout heuristics)** so pages render accurately both
 * before and after THBWiki's semantic template rollout.
 */
object TemplateContract {

    // -------------------------------------------------------------------------
    // Machine-readable `data-thb-*` attributes (whitelisted by MW 1.39 & 1.47 Sanitizer)
    // -------------------------------------------------------------------------
    const val ATTR_BLOCK = "data-thb-block"
    const val ATTR_VERSION = "data-thb-v"
    const val ATTR_VARIANT = "data-thb-variant"
    const val ATTR_SLOT = "data-thb-slot"
    const val ATTR_PLATFORM = "data-thb-platform"
    const val ATTR_ID = "data-thb-id"
    const val ATTR_TYPE = "data-thb-type"
    const val ATTR_AUDIO_URL = "data-thb-audio-url"
    const val ATTR_AUDIO_TYPE = "data-thb-audio-type"
    const val ATTR_MIDI_FILE = "data-thb-midi-file"
    const val ATTR_PAGE_TYPE = "data-thb-page-type"
    const val ATTR_SHOP = "data-thb-shop"
    const val ATTR_LABEL = "data-thb-label"
    const val ATTR_FALLBACK = "data-thb-fallback"
    const val ATTR_MEDIA = "data-thb-media"
    const val ATTR_DATE = "data-thb-date"
    const val ATTR_RATING = "data-thb-rating"
    const val ATTR_RATING_COND = "data-thb-rating-cond"

    // -------------------------------------------------------------------------
    // Standardized `template-*` family & slot classes
    // -------------------------------------------------------------------------

    // Quotes, citations, pager, store, sysreq, booths, spellcards, book layout
    const val CLASS_QUOTE = "template-quote"
    const val CLASS_TQUOTE = "template-tquote"
    const val CLASS_RQUOTE = "template-rquote"
    const val CLASS_CQUOTE2 = "template-cquote2"
    const val CLASS_OQUOTE = "template-oquote"
    const val CLASS_QUOTE_CLASSIC = "template-quote-classic"
    const val CLASS_QUOTE_BODY = "template-quote-body"
    const val CLASS_QUOTE_CITE = "template-quote-cite"
    const val CLASS_QUOTE_DECOR = "template-quote-decor"
    const val CLASS_QUOTE_HIDDEN = "template-quote-hidden"
    const val CLASS_QUOTE_SHOWN = "template-quote-shown"

    const val CLASS_FACT = "template-fact"
    const val CLASS_FACT_SCOPE = "template-fact-scope"
    const val CLASS_NOFACT = "template-nofact"
    const val CLASS_NOFACT_SCOPE = "template-nofact-scope"
    const val CLASS_FANWORK_REF = "template-fanwork-ref"
    const val CLASS_FANWORK_REF_SCOPE = "template-fanwork-ref-scope"

    const val CLASS_STORE_LINKS = "template-store-links"
    const val CLASS_STORE_LINK = "template-store-link"

    const val CLASS_SUBPAGE_NAV = "template-subpage-nav"
    const val CLASS_SUBPAGE_NAV_PREV = "template-subpage-nav-prev"
    const val CLASS_SUBPAGE_NAV_CENTER = "template-subpage-nav-center"
    const val CLASS_SUBPAGE_NAV_NEXT = "template-subpage-nav-next"
    const val CLASS_SUBPAGE_NAV_ARROW_PREV = "template-subpage-nav-arrow-prev"
    const val CLASS_SUBPAGE_NAV_ARROW_NEXT = "template-subpage-nav-arrow-next"

    const val CLASS_SPELLCARD_SHOWCASE = "template-spellcard-showcase"
    const val CLASS_SPELLCARD_MEDIA = "template-spellcard-media"
    const val CLASS_SPELLCARD_DESC = "template-spellcard-desc"

    const val CLASS_SYSREQ = "template-sysreq"

    const val CLASS_BOOTH_LIST = "template-booth-list"
    const val CLASS_BOOTH_CODE = "template-booth-code"
    const val CLASS_BOOTH_CIRCLE = "template-booth-circle"
    const val CLASS_BOOTH_OFFICIAL = "template-booth-official"
    const val CLASS_BOOTH_PROMO = "template-booth-promo"
    const val CLASS_BOOTH_NOTE = "template-booth-note"

    const val CLASS_LAYOUT_SPLIT = "template-layout-split"
    const val CLASS_BOOK_LAYOUT = "template-book-layout"
    const val CLASS_BOOK_TOC = "template-book-toc"
    const val CLASS_MANUAL_SPEC = "template-manual-spec"

    // Unified Infoboxes & responsive mobile duplicates
    const val CLASS_INFOBOX = "template-infobox"
    const val CLASS_BOOK_INFOBOX = "template-book-infobox"
    const val CLASS_MOBILE_DUPLICATE = "template-mobile-duplicate"

    // Media embeds, audio, collapsible, tracklists & events
    const val CLASS_EMBED = "template-embed"
    const val CLASS_ALBUM_AUDIO = "template-album-audio"
    const val CLASS_AUDIO = "template-audio"
    const val CLASS_AUDIO_TITLE = "template-audio-title"
    const val CLASS_MUSIC_FILES = "template-music-files"
    const val CLASS_TRACKLIST = "template-tracklist"
    const val CLASS_VIDEO_PROGRAM_LIST = "template-video-program-list"
    const val CLASS_CHARACTER_APPEARANCES = "template-character-appearances"
    const val CLASS_GROUP_CELL = "template-group-cell"
    const val CLASS_CELL_YES = "template-cell-yes"
    const val CLASS_CELL_NO = "template-cell-no"
    const val CLASS_VERTICAL_GALLERY = "template-vertical-gallery"
    const val CLASS_STORE_BONUS = "template-store-bonus"
    const val CLASS_COLLAPSIBLE = "template-collapsible"
    const val CLASS_HIDE = "template-hide"
    const val CLASS_COLLAPSIBLE_TITLE = "template-collapsible-title"
    const val CLASS_HIDE_TITLE = "template-hide-title"
    const val CLASS_HIDE_CONTENT = "template-hide-content"

    // Inline badges, heimu, notices, hatnotes, filters, home portal
    const val CLASS_SEARCH_LINK = "template-search-link"
    const val CLASS_HEIMU = "template-heimu"
    const val CLASS_TOOLTIP = "template-tooltip"
    const val CLASS_GAME_INPUT = "template-game-input"
    const val CLASS_INLINE_BADGE = "template-inline-badge"
    const val CLASS_STATUS_BADGE = "template-status-badge"
    const val CLASS_IMAGE_SOURCE = "template-image-source"
    const val CLASS_CITATION = "template-citation"
    const val CLASS_VOICE_CREDIT = "template-voice-credit"
    const val CLASS_APPEARANCE_MINOR = "template-appearance-minor"
    const val CLASS_NOTICE = "template-notice"
    const val CLASS_INFO = "template-info"
    const val CLASS_FMBOX = "template-fmbox"
    const val CLASS_NOTICE_TEXT = "template-notice-text"
    const val CLASS_PAGE_HEADER = "template-page-header"
    const val CLASS_SPOILER = "template-spoiler"
    const val CLASS_HATNOTE = "template-hatnote"
    const val CLASS_CATMAIN = "template-catmain"
    const val CLASS_PRE = "template-pre"
    const val CLASS_CODE_DEMO = "template-code-demo"
    const val CLASS_EXTERNAL_BOX = "template-external-box"
    const val CLASS_NETA_CARD = "template-neta-card"
    const val CLASS_NETA_FILTER = "template-neta-filter"
    const val CLASS_LIST_FILTER = "template-list-filter"
    const val CLASS_WORK_CARD = "template-work-card"
    const val CLASS_SKILL_INFO = "template-skill-info"
    const val CLASS_WIDGET = "template-widget"
    const val CLASS_WIDGET_CALENDAR = "template-widget-calendar"
    const val CLASS_HOME_HOT_NEWS = "template-home-hot-news"
    const val CLASS_HOME_OFFICIAL_UPDATES = "template-home-official-updates"
    const val CLASS_HIDDEN_HEADING = "template-hidden-heading"
    const val CLASS_WEB_ONLY = "template-web-only"
    const val CLASS_AGE_GATE = "template-age-gate"

    fun blockType(el: Element): String =
        el.attr(ATTR_BLOCK).trim().lowercase()

    fun variant(el: Element): String =
        el.attr(ATTR_VARIANT).trim().lowercase()

    fun slot(el: Element): String =
        el.attr(ATTR_SLOT).trim().lowercase()

    fun hasAnyClass(el: Element, vararg classes: String): Boolean =
        classes.any { el.hasClass(it) }

    fun isIgnored(el: Element): Boolean =
        blockType(el) == "ignore" ||
            slot(el) == "ignore" ||
            el.hasClass(CLASS_MOBILE_DUPLICATE)

    fun isLayoutUnwrap(el: Element): Boolean =
        blockType(el) == "layout-unwrap" ||
            hasAnyClass(el, CLASS_LAYOUT_SPLIT, CLASS_BOOK_LAYOUT)

    fun isMobileDuplicate(el: Element): Boolean =
        el.hasClass(CLASS_MOBILE_DUPLICATE) ||
            el.hasClass("cover-artwork-mobile") ||
            el.hasClass("bonus-image-mobile")

    fun isFilterWidget(el: Element): Boolean =
        el.id().equals("filter", ignoreCase = true) ||
            hasAnyClass(el, CLASS_NETA_FILTER, CLASS_LIST_FILTER)

    fun isWebOnly(el: Element): Boolean =
        el.hasClass(CLASS_WEB_ONLY) ||
            el.attr(ATTR_FALLBACK).equals("web-interactive", ignoreCase = true)

    fun isExcludedFromNavbox(el: Element): Boolean =
        isFilterWidget(el) || isWebOnly(el)

    fun findSlot(container: Element, slotName: String, vararg fallbackClasses: String): Element? {
        container.selectFirst("[$ATTR_SLOT=\"$slotName\"]")?.let { return it }
        for (cls in fallbackClasses) {
            container.selectFirst(".$cls")?.let { return it }
        }
        return null
    }
}
