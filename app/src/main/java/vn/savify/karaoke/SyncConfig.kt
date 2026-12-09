package vn.savify.karaoke

/**
 * Cau hinh Supabase cho "Dong bo" Yeu thich giua cac TV. DIEN 2 GIA TRI NAY roi build lai:
 *  - URL: Supabase > Project Settings > API > Project URL (dang https://xxxx.supabase.co)
 *  - ANON_KEY: cung trang do, o "anon public" (khoa nay duoc phep de lo trong app; bang du lieu duoc khoa bang RLS, chi di qua 2 ham sync_get / sync_put).
 * De trong thi nut Dong bo chi bao "chua cau hinh".
 */
object SyncConfig {
    const val URL = "https://zqrovodluqfkljxwjpma.supabase.co"
    const val ANON_KEY = "sb_publishable_EMQJvCYMXCJ_qrpNbQuXZA_XsX-PYQF"
}
