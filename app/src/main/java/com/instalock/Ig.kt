package com.instalock

// Instagram, browser URL bar, and Settings view resource IDs.
// Note: in Instagram's layout IDs, "reel" = stories and "clips" = Reels.
object Ig {
    const val PKG = "com.instagram.android"

    // Bottom navigation tabs
    const val TAB_BAR = "$PKG:id/tab_bar"
    const val FEED_TAB = "$PKG:id/feed_tab"
    const val CLIPS_TAB = "$PKG:id/clips_tab"
    const val DIRECT_TAB = "$PKG:id/direct_tab"
    const val SEARCH_TAB = "$PKG:id/search_tab"
    const val PROFILE_TAB = "$PKG:id/profile_tab"

    // Main surface containers
    const val ROOT_CLIPS = "$PKG:id/root_clips_layout"
    const val CLIPS_VIEWER_CONTAINER = "$PKG:id/clips_viewer_container"
    const val CLIPS_VIEW_PAGER = "$PKG:id/clips_viewer_view_pager"
    const val CLIPS_ACTION_BAR = "$PKG:id/clips_viewer_action_bar"
    const val CLIPS_ACTION_BAR_TABS = "$PKG:id/action_bar_tab_layout"

    const val FEED_LIST = "$PKG:id/sticky_header_list"
    const val FEED_REFRESH = "$PKG:id/refreshable_container"
    const val FEED_CONTAINER = "$PKG:id/layout_container_main"
    const val LISTVIEW_PARENT = "$PKG:id/layout_listview_parent_container"
    const val REELS_TRAY = "$PKG:id/reels_tray_container"
    const val ACTION_BAR_TITLE = "$PKG:id/action_bar_title"
    const val CONTEXT_MENU = "$PKG:id/context_menu"
    const val CONTEXT_MENU_LIST = "$PKG:id/context_menu_options_list"
    const val TITLE_LOGO = "$PKG:id/title_logo"
    const val TITLE_LOGO_CHEVRON = "$PKG:id/title_logo_chevron_container"

    val ALT_FEED_TITLES = setOf(
        "following",
        "favorites",
        "favourites",
        "siguiendo",
        "favoritos",
        "abonnements",
        "favoris",
        "gefolgt",
        "favoriten",
        "seguiti",
        "preferiti",
        "seguindo",
    )

    // Explore and Search
    const val EXPLORE_ACTION_BAR = "$PKG:id/explore_action_bar"
    const val EXPLORE_ACTION_BAR_CONTAINER = "$PKG:id/explore_action_bar_container"
    const val EXPLORE_GRID = "$PKG:id/grid_card_layout_container"
    const val EXPLORE_PILL_BAR = "$PKG:id/pill_bar_rv"
    const val SEARCH_SECTION = "$PKG:id/search_section_container"
    const val SEARCH_EDIT_TEXT = "$PKG:id/action_bar_search_edit_text"
    const val SEARCH_USER_CONTAINER = "$PKG:id/row_search_user_container"
    const val SEARCH_KEYWORD_TITLE = "$PKG:id/row_search_keyword_title"
    const val ACTION_BAR_BACK = "$PKG:id/action_bar_button_back"

    // Profile
    const val PROFILE_FRAGMENT = "$PKG:id/user_detail_fragment"
    const val PROFILE_ACTION_BAR = "$PKG:id/profile_action_bar"
    const val PROFILE_HEADER = "$PKG:id/profile_header_container"

    // Feed rows & action bars
    const val ROW_HEADER = "$PKG:id/row_feed_profile_header"
    const val ROW_MEDIA = "$PKG:id/row_feed_photo_imageview"
    const val ROW_BUTTONS = "$PKG:id/row_feed_view_group_buttons"
    const val ROW_USERNAME = "$PKG:id/row_feed_photo_profile_name"
    const val ACTION_BAR = "$PKG:id/action_bar_LinearLayout"
    const val FEED_ACTION_BAR = "$PKG:id/main_feed_action_bar"

    // Direct messaging markers (avoid bare "direct_" because of direct_tab)
    val DIRECT_MARKERS = listOf(
        "$PKG:id/direct_inbox",
        "$PKG:id/inbox_refreshable_thread_list",
        "$PKG:id/direct_thread",
        "$PKG:id/row_thread_",
        "$PKG:id/thread_message_list",
        "$PKG:id/message_composer",
    )

    // Message input IDs inside an open DM thread so the bottom pill never covers typing
    val DIRECT_COMPOSER_IDS = listOf(
        "$PKG:id/row_thread_composer_edittext",
        "$PKG:id/message_composer",
        "$PKG:id/thread_message_list",
        "$PKG:id/direct_thread_composer_container",
    )

    // Reels / clips viewer markers
    val CLIPS_MARKERS = listOf(
        "$PKG:id/clips_viewer_",
        "$PKG:id/root_clips_layout",
        "$PKG:id/clips_linear_layout_container",
        "$PKG:id/clips_media_component",
        "$PKG:id/media_viewer",
        "$PKG:id/single_media_feed",
    )

    // Story viewer IDs (exact IDs so stories tray avatars on the feed don't match)
    val STORY_VIEWER_IDS = listOf(
        "$PKG:id/reel_viewer_root",
        "$PKG:id/reel_viewer_media_container",
        "$PKG:id/reel_viewer_texture_view",
        "$PKG:id/reel_view_pager",
        "$PKG:id/reel_progress_bar",
        "$PKG:id/toolbar_reel_progress_bar",
    )

    // Open comments bottom sheet IDs (excludes comment_button / comment_count)
    val COMMENT_SHEET_IDS = listOf(
        "$PKG:id/comment_composer_parent_updated",
        "$PKG:id/layout_comment_thread_edittext",
        "$PKG:id/layout_comment_thread_edittext_multiline",
        "$PKG:id/comment_composer_text_parent",
        "$PKG:id/comment_overswipe_dismiss_container",
        "$PKG:id/layout_comment_thread_parent",
        "$PKG:id/comment_composer_parent",
        "$PKG:id/comments_sheet_container",
        "$PKG:id/comment_list_recycler_view",
    )

    val COMMENT_SHEET_FAST_IDS = listOf(
        "$PKG:id/comment_composer_parent_updated",
        "$PKG:id/layout_comment_thread_edittext",
    )

    val COMMENT_SHEET_MARKERS = listOf(
        "$PKG:id/layout_comment_",
        "$PKG:id/row_comment_",
        "$PKG:id/comment_composer",
        "$PKG:id/comments_sheet",
        "$PKG:id/comment_list",
        "$PKG:id/comments_v2_",
    )

    val AUTHOR_IDS = listOf(
        "$PKG:id/clips_author_username",
        "$PKG:id/clips_viewer_username",
        "$PKG:id/row_feed_photo_profile_name",
        "$PKG:id/username",
    )

    val IDENTITY_IDS = listOf(
        "$PKG:id/clips_author_username",
        "$PKG:id/clips_caption_component",
        "$PKG:id/clips_viewer_username",
        "$PKG:id/row_feed_photo_profile_name",
        "$PKG:id/username",
    )

    val BROWSER_URL_BARS: Map<String, List<String>> = mapOf(
        "com.android.chrome" to listOf("com.android.chrome:id/url_bar"),
        "com.chrome.beta" to listOf("com.chrome.beta:id/url_bar"),
        "com.chrome.dev" to listOf("com.chrome.dev:id/url_bar"),
        "com.sec.android.app.sbrowser" to listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
        "org.mozilla.firefox" to listOf("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"),
        "org.mozilla.fenix" to listOf("org.mozilla.fenix:id/mozac_browser_toolbar_url_view"),
        "com.brave.browser" to listOf("com.brave.browser:id/url_bar"),
        "com.microsoft.emmx" to listOf("com.microsoft.emmx:id/url_bar"),
        "com.opera.browser" to listOf("com.opera.browser:id/url_field"),
        "com.vivaldi.browser" to listOf("com.vivaldi.browser:id/url_bar"),
        "com.duckduckgo.mobile.android" to listOf("com.duckduckgo.mobile.android:id/omnibarTextInput"),
    )

    val SETTINGS_PACKAGES = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.sec.android.app.launcher",
    )
}
