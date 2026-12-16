package com.gsiboot;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runtime localisation for the hand-built UI.
 *
 * <p>The app has no XML layouts and every label is built in Java, so Android's resource
 * localisation cannot reach it. This class keeps a compact English-to-translation table and
 * wraps text at the two places every label passes through ({@link M3#text} and
 * {@link Widgets.MorphButton}). Longer phrases are also replaced inside dynamic strings such as
 * "Root backend: ...", so status lines are translated without rewriting every builder.</p>
 */
final class L {
    static final String SYSTEM = "", EN = "en", AR = "ar", IT = "it", PL = "pl", ZH = "zh", KO = "ko";
    static final String[] TAGS = {SYSTEM, EN, AR, IT, PL, ZH, KO};
    static final String[] NAMES = {"System language", "English", "العربية", "Italiano", "Polski", "中文", "한국어"};

    private static final Map<String, Map<String, String>> TABLES = new HashMap<>();
    private static final Map<String, List<Map.Entry<String, String>>> PHRASES = new HashMap<>();
    private static String tag = EN;
    private static Locale locale = Locale.ENGLISH;
    private static boolean system = true;

    static {
        Map<String, String> ar = new HashMap<>(), it = new HashMap<>(), pl = new HashMap<>(),
                zh = new HashMap<>(), ko = new HashMap<>();
        add(ar, it, pl, zh, ko);
        TABLES.put(AR, ar); TABLES.put(IT, it); TABLES.put(PL, pl); TABLES.put(ZH, zh); TABLES.put(KO, ko);
        for (Map.Entry<String, Map<String, String>> e : TABLES.entrySet()) {
            List<Map.Entry<String, String>> list = new ArrayList<>(e.getValue().entrySet());
            Collections.sort(list, new Comparator<Map.Entry<String, String>>() {
                @Override public int compare(Map.Entry<String, String> a, Map.Entry<String, String> b) {
                    return b.getKey().length() - a.getKey().length();
                }
            });
            PHRASES.put(e.getKey(), list);
        }
    }

    private L() {}

    private static void k(Map<String, String> ar, Map<String, String> it, Map<String, String> pl,
                          Map<String, String> zh, Map<String, String> ko,
                          String en, String a, String i, String p, String z, String r) {
        ar.put(en, a); it.put(en, i); pl.put(en, p); zh.put(en, z); ko.put(en, r);
    }

    private static void add(Map<String, String> ar, Map<String, String> it, Map<String, String> pl,
                            Map<String, String> zh, Map<String, String> ko) {
        k(ar, it, pl, zh, ko, "Boot", "التشغيل", "Avvio", "Uruchamianie", "启动", "부팅");
        k(ar, it, pl, zh, ko, "Library", "المكتبة", "Libreria", "Biblioteka", "资料库", "라이브러리");
        k(ar, it, pl, zh, ko, "Catalog", "الكتالوج", "Catalogo", "Katalog", "目录", "카탈로그");
        k(ar, it, pl, zh, ko, "Fixes", "الإصلاحات", "Correzioni", "Poprawki", "修复", "수정");
        k(ar, it, pl, zh, ko, "Settings", "الإعدادات", "Impostazioni", "Ustawienia", "设置", "설정");
        k(ar, it, pl, zh, ko, "Guest", "الضيف", "Ospite", "Gość", "访客", "게스트");
        k(ar, it, pl, zh, ko, "Root", "الروت", "Root", "Root", "Root", "루트");
        k(ar, it, pl, zh, ko, "STATUS", "الحالة", "STATO", "STAN", "状态", "상태");
        k(ar, it, pl, zh, ko, "NO ROOT", "لا يوجد روت", "NESSUN ROOT", "BRAK ROOT", "无 ROOT", "ROOT 없음");
        k(ar, it, pl, zh, ko, "RUNNING", "قيد التشغيل", "IN ESECUZIONE", "DZIAŁA", "运行中", "실행 중");
        k(ar, it, pl, zh, ko, "READY", "جاهز", "PRONTO", "GOTOWE", "就绪", "준비됨");
        k(ar, it, pl, zh, ko, "Root needed", "الروت مطلوب", "Root necessario", "Wymagany root", "需要 Root", "Root 필요");
        k(ar, it, pl, zh, ko, "Guest is running", "الضيف قيد التشغيل", "L'ospite è in esecuzione", "Gość działa", "访客正在运行", "게스트 실행 중");
        k(ar, it, pl, zh, ko, "Ready to boot", "جاهز للتشغيل", "Pronto per l'avvio", "Gotowe do uruchomienia", "可以启动", "부팅 준비 완료");
        k(ar, it, pl, zh, ko, "Add an image", "أضف صورة", "Aggiungi un'immagine", "Dodaj obraz", "添加镜像", "이미지 추가");
        k(ar, it, pl, zh, ko, "Boot guest", "تشغيل الضيف", "Avvia ospite", "Uruchom gościa", "启动访客", "게스트 부팅");
        k(ar, it, pl, zh, ko, "Get temporary root", "الحصول على روت مؤقت", "Ottieni root temporaneo", "Uzyskaj tymczasowy root", "获取临时 Root", "임시 Root 받기");
        k(ar, it, pl, zh, ko, "Return to host", "العودة إلى المضيف", "Torna all'host", "Wróć do hosta", "返回主机", "호스트로 돌아가기");
        k(ar, it, pl, zh, ko, "Test root", "اختبار الروت", "Verifica root", "Testuj root", "测试 Root", "Root 테스트");
        k(ar, it, pl, zh, ko, "Load", "تحميل", "Carica", "Wczytaj", "加载", "불러오기");
        k(ar, it, pl, zh, ko, "Save current…", "حفظ الحالي…", "Salva corrente…", "Zapisz bieżące…", "保存当前…", "현재 저장…");
        k(ar, it, pl, zh, ko, "Update", "تحديث", "Aggiorna", "Aktualizuj", "更新", "업데이트");
        k(ar, it, pl, zh, ko, "Delete", "حذف", "Elimina", "Usuń", "删除", "삭제");
        k(ar, it, pl, zh, ko, "Create", "إنشاء", "Crea", "Utwórz", "创建", "만들기");
        k(ar, it, pl, zh, ko, "Refresh", "تحديث", "Aggiorna", "Odśwież", "刷新", "새로 고침");
        k(ar, it, pl, zh, ko, "Copy", "نسخ", "Copia", "Kopiuj", "复制", "복사");
        k(ar, it, pl, zh, ko, "Share", "مشاركة", "Condividi", "Udostępnij", "分享", "공유");
        k(ar, it, pl, zh, ko, "Diagnostics", "التشخيص", "Diagnostica", "Diagnostyka", "诊断", "진단");
        k(ar, it, pl, zh, ko, "Clear", "مسح", "Cancella", "Wyczyść", "清除", "지우기");
        k(ar, it, pl, zh, ko, "Cancel", "إلغاء", "Annulla", "Anuluj", "取消", "취소");
        k(ar, it, pl, zh, ko, "OK", "حسناً", "OK", "OK", "确定", "확인");
        k(ar, it, pl, zh, ko, "Close", "إغلاق", "Chiudi", "Zamknij", "关闭", "닫기");
        k(ar, it, pl, zh, ko, "Continue", "متابعة", "Continua", "Kontynuuj", "继续", "계속");
        k(ar, it, pl, zh, ko, "Save", "حفظ", "Salva", "Zapisz", "保存", "저장");
        k(ar, it, pl, zh, ko, "Add", "إضافة", "Aggiungi", "Dodaj", "添加", "추가");
        k(ar, it, pl, zh, ko, "Remove", "إزالة", "Rimuovi", "Usuń", "移除", "제거");
        k(ar, it, pl, zh, ko, "Download", "تنزيل", "Scarica", "Pobierz", "下载", "다운로드");
        k(ar, it, pl, zh, ko, "Downloaded", "تم التنزيل", "Scaricato", "Pobrano", "已下载", "다운로드됨");
        k(ar, it, pl, zh, ko, "Cancel download", "إلغاء التنزيل", "Annulla download", "Anuluj pobieranie", "取消下载", "다운로드 취소");
        k(ar, it, pl, zh, ko, "Pause queue", "إيقاف قائمة الانتظار", "Metti in pausa la coda", "Wstrzymaj kolejkę", "暂停队列", "대기열 일시정지");
        k(ar, it, pl, zh, ko, "Resume queue", "استئناف قائمة الانتظار", "Riprendi la coda", "Wznów kolejkę", "恢复队列", "대기열 재개");
        k(ar, it, pl, zh, ko, "Clear queue", "مسح قائمة الانتظار", "Svuota la coda", "Wyczyść kolejkę", "清空队列", "대기열 지우기");
        k(ar, it, pl, zh, ko, "Wi-Fi only", "Wi-Fi فقط", "Solo Wi-Fi", "Tylko Wi-Fi", "仅 Wi-Fi", "Wi-Fi 전용");
        k(ar, it, pl, zh, ko, "App theme", "سمة التطبيق", "Tema dell'app", "Motyw aplikacji", "应用主题", "앱 테마");
        k(ar, it, pl, zh, ko, "Appearance", "المظهر", "Aspetto", "Wygląd", "外观", "화면");
        k(ar, it, pl, zh, ko, "Root method", "طريقة الروت", "Metodo root", "Metoda root", "Root 方式", "Root 방식");
        k(ar, it, pl, zh, ko, "Updates", "التحديثات", "Aggiornamenti", "Aktualizacje", "更新", "업데이트");
        k(ar, it, pl, zh, ko, "Language", "اللغة", "Lingua", "Język", "语言", "언어");
        k(ar, it, pl, zh, ko, "System language", "لغة النظام", "Lingua di sistema", "Język systemu", "系统语言", "시스템 언어");
        k(ar, it, pl, zh, ko, "Arabic", "العربية", "Arabo", "Arabski", "阿拉伯语", "아랍어");
        k(ar, it, pl, zh, ko, "Italian", "الإيطالية", "Italiano", "Włoski", "意大利语", "이탈리아어");
        k(ar, it, pl, zh, ko, "Polish", "البولندية", "Polacco", "Polski", "波兰语", "폴란드어");
        k(ar, it, pl, zh, ko, "Chinese", "الصينية", "Cinese", "Chiński", "中文", "중국어");
        k(ar, it, pl, zh, ko, "Korean", "الكورية", "Coreano", "Koreański", "韩语", "한국어");
        k(ar, it, pl, zh, ko, "Boot profiles", "ملفات التشغيل", "Profili di avvio", "Profile rozruchu", "启动配置", "부팅 프로필");
        k(ar, it, pl, zh, ko, "Guest slots", "فتحات الضيف", "Slot ospite", "Sloty gościa", "访客槽位", "게스트 슬롯");
        k(ar, it, pl, zh, ko, "Boot last good", "تشغيل آخر ناجح", "Avvia ultimo valido", "Uruchom ostatni dobry", "启动上次可用", "마지막 정상 부팅");
        k(ar, it, pl, zh, ko, "Snapshot", "لقطة", "Istantanea", "Migawka", "快照", "스냅샷");
        k(ar, it, pl, zh, ko, "Rollback", "استرجاع", "Ripristina", "Przywróć", "回滚", "롤백");
        k(ar, it, pl, zh, ko, "Clone…", "استنساخ…", "Clona…", "Klonuj…", "克隆…", "복제…");
        k(ar, it, pl, zh, ko, "Reset", "إعادة تعيين", "Reimposta", "Resetuj", "重置", "초기화");
        k(ar, it, pl, zh, ko, "Export…", "تصدير…", "Esporta…", "Eksportuj…", "导出…", "내보내기…");
        k(ar, it, pl, zh, ko, "Import…", "استيراد…", "Importa…", "Importuj…", "导入…", "가져오기…");
        k(ar, it, pl, zh, ko, "Auto-snapshot before boot", "لقطة تلقائية قبل التشغيل", "Istantanea automatica prima dell'avvio", "Automatyczna migawka przed uruchomieniem", "启动前自动快照", "부팅 전 자동 스냅샷");
        k(ar, it, pl, zh, ko, "Last successful boot", "آخر تشغيل ناجح", "Ultimo avvio riuscito", "Ostatnie udane uruchomienie", "上次成功启动", "마지막 성공 부팅");
        k(ar, it, pl, zh, ko, "Last boot result", "نتيجة آخر تشغيل", "Esito ultimo avvio", "Wynik ostatniego uruchomienia", "上次启动结果", "마지막 부팅 결과");
        k(ar, it, pl, zh, ko, "Why did it fail?", "لماذا فشل؟", "Perché è fallito?", "Dlaczego się nie udało?", "为什么失败？", "왜 실패했나요?");
        k(ar, it, pl, zh, ko, "Details", "التفاصيل", "Dettagli", "Szczegóły", "详情", "세부 정보");
        k(ar, it, pl, zh, ko, "Host apps", "تطبيقات المضيف", "App host", "Aplikacje hosta", "主机应用", "호스트 앱");
        k(ar, it, pl, zh, ko, "Choose apps…", "اختيار التطبيقات…", "Scegli app…", "Wybierz aplikacje…", "选择应用…", "앱 선택…");
        k(ar, it, pl, zh, ko, "Stage apps", "تجهيز التطبيقات", "Prepara app", "Przygotuj aplikacje", "准备应用", "앱 준비");
        k(ar, it, pl, zh, ko, "Clear staged", "مسح المجهز", "Cancella preparate", "Wyczyść przygotowane", "清除已准备", "준비된 항목 지우기");
        k(ar, it, pl, zh, ko, "Root grants", "منح الروت", "Autorizzazioni root", "Uprawnienia root", "Root 授权", "Root 권한");
        k(ar, it, pl, zh, ko, "Grant root", "منح الروت", "Concedi root", "Przyznaj root", "授予 Root", "Root 부여");
        k(ar, it, pl, zh, ko, "Revoke all", "إلغاء الكل", "Revoca tutto", "Odbierz wszystko", "全部撤销", "모두 취소");
        k(ar, it, pl, zh, ko, "Audit log", "سجل التدقيق", "Registro controlli", "Dziennik audytu", "审计日志", "감사 로그");
        k(ar, it, pl, zh, ko, "Root log", "سجل الروت", "Log root", "Dziennik root", "Root 日志", "Root 로그");
        k(ar, it, pl, zh, ko, "Denials", "الرفض", "Rifiuti", "Odmowy", "拒绝", "거부");
        k(ar, it, pl, zh, ko, "Expires", "ينتهي", "Scade", "Wygasa", "到期", "만료");
        k(ar, it, pl, zh, ko, "Forever", "دائمًا", "Per sempre", "Zawsze", "永久", "영구");
        k(ar, it, pl, zh, ko, "1 hour", "ساعة واحدة", "1 ora", "1 godzina", "1 小时", "1시간");
        k(ar, it, pl, zh, ko, "24 hours", "24 ساعة", "24 ore", "24 godziny", "24 小时", "24시간");
        k(ar, it, pl, zh, ko, "7 days", "7 أيام", "7 giorni", "7 dni", "7 天", "7일");
        k(ar, it, pl, zh, ko, "30 days", "30 يومًا", "30 giorni", "30 dni", "30 天", "30일");
        k(ar, it, pl, zh, ko, "Allow", "سماح", "Consenti", "Zezwól", "允许", "허용");
        k(ar, it, pl, zh, ko, "Deny", "رفض", "Nega", "Odmów", "拒绝", "거부");
        k(ar, it, pl, zh, ko, "Storage", "التخزين", "Archiviazione", "Pamięć", "存储", "저장공간");
        k(ar, it, pl, zh, ko, "System images", "صور النظام", "Immagini di sistema", "Obrazy systemu", "系统镜像", "시스템 이미지");
        k(ar, it, pl, zh, ko, "Private userdata", "بيانات المستخدم الخاصة", "Dati utente privati", "Prywatne dane użytkownika", "私有用户数据", "개인 사용자 데이터");
        k(ar, it, pl, zh, ko, "Userdata backups", "نسخ بيانات المستخدم", "Backup dati utente", "Kopie danych użytkownika", "用户数据备份", "사용자 데이터 백업");
        k(ar, it, pl, zh, ko, "File overlays", "تراكبات الملفات", "Overlay file", "Nakładki plików", "文件覆盖", "파일 오버레이");
        k(ar, it, pl, zh, ko, "Clean temp files", "مسح الملفات المؤقتة", "Pulisci file temporanei", "Wyczyść pliki tymczasowe", "清理临时文件", "임시 파일 정리");
        k(ar, it, pl, zh, ko, "Upload image", "رفع صورة", "Carica immagine", "Prześlij obraz", "上传镜像", "이미지 업로드");
        k(ar, it, pl, zh, ko, "Verify", "التحقق", "Verifica", "Sprawdź", "校验", "확인");
        k(ar, it, pl, zh, ko, "Rename", "إعادة تسمية", "Rinomina", "Zmień nazwę", "重命名", "이름 변경");
        k(ar, it, pl, zh, ko, "New partition", "قسم جديد", "Nuova partizione", "Nowa partycja", "新建分区", "새 파티션");
        k(ar, it, pl, zh, ko, "Backup selected", "نسخ المحدد احتياطيًا", "Esegui backup selezionato", "Kopiuj wybrane", "备份所选", "선택 항목 백업");
        k(ar, it, pl, zh, ko, "Restore", "استعادة", "Ripristina", "Przywróć", "恢复", "복원");
        k(ar, it, pl, zh, ko, "Verify backup", "التحقق من النسخة", "Verifica backup", "Sprawdź kopię", "校验备份", "백업 확인");
        k(ar, it, pl, zh, ko, "Resize…", "تغيير الحجم…", "Ridimensiona…", "Zmień rozmiar…", "调整大小…", "크기 조정…");
        k(ar, it, pl, zh, ko, "Find duplicates", "البحث عن المكرر", "Trova duplicati", "Znajdź duplikaty", "查找重复", "중복 찾기");
        k(ar, it, pl, zh, ko, "Sources", "المصادر", "Sorgenti", "Źródła", "来源", "소스");
        k(ar, it, pl, zh, ko, "Available images", "الصور المتاحة", "Immagini disponibili", "Dostępne obrazy", "可用镜像", "사용 가능한 이미지");
        k(ar, it, pl, zh, ko, "Verified only", "الموثّق فقط", "Solo verificati", "Tylko zweryfikowane", "仅已验证", "확인된 항목만");
        k(ar, it, pl, zh, ko, "Search GSI catalog", "البحث في كتالوج GSI", "Cerca nel catalogo GSI", "Szukaj w katalogu GSI", "搜索 GSI 目录", "GSI 카탈로그 검색");
        k(ar, it, pl, zh, ko, "Bundles", "الحزم", "Pacchetti", "Pakiety", "套件", "번들");
        k(ar, it, pl, zh, ko, "My profiles", "ملفاتي", "I miei profili", "Moje profile", "我的配置", "내 프로필");
        k(ar, it, pl, zh, ko, "All fixes", "كل الإصلاحات", "Tutte le correzioni", "Wszystkie poprawki", "所有修复", "모든 수정");
        k(ar, it, pl, zh, ko, "All on", "الكل تشغيل", "Tutti attivi", "Wszystko włączone", "全部开启", "모두 켜기");
        k(ar, it, pl, zh, ko, "All off", "الكل إيقاف", "Tutti disattivati", "Wszystko wyłączone", "全部关闭", "모두 끄기");
        k(ar, it, pl, zh, ko, "Share photos and files", "مشاركة الصور والملفات", "Condividi foto e file", "Udostępniaj zdjęcia i pliki", "分享照片和文件", "사진 및 파일 공유");
        k(ar, it, pl, zh, ko, "SELinux permissive", "SELinux متساهل", "SELinux permissivo", "SELinux permisywny", "SELinux 宽容", "SELinux 허용");
        k(ar, it, pl, zh, ko, "Safety timeout", "مهلة الأمان", "Timeout di sicurezza", "Limit czasu", "安全超时", "안전 시간 제한");
        k(ar, it, pl, zh, ko, "Activity", "النشاط", "Attività", "Aktywność", "活动", "활동");
        k(ar, it, pl, zh, ko, "Boot logs", "سجلات التشغيل", "Log di avvio", "Logi rozruchu", "启动日志", "부팅 로그");
        k(ar, it, pl, zh, ko, "No image selected.", "لم يتم اختيار صورة.", "Nessuna immagine selezionata.", "Nie wybrano obrazu.", "未选择镜像。", "이미지를 선택하지 않았습니다.");
        k(ar, it, pl, zh, ko, "Metadata not recorded yet. Tap Verify.", "لم يتم تسجيل البيانات الوصفية بعد. اضغط تحقق.", "Metadati non ancora registrati. Tocca Verifica.", "Metadane nie zostały zapisane. Dotknij Sprawdź.", "尚未记录元数据。点击校验。", "메타데이터가 아직 없습니다. 확인을 누르세요.");
        k(ar, it, pl, zh, ko, "Guest root", "روت الضيف", "Root ospite", "Root gościa", "访客 Root", "게스트 Root");
        k(ar, it, pl, zh, ko, "Grant root to apps", "منح الروت للتطبيقات", "Concedi root alle app", "Przyznaj root aplikacjom", "授予应用 Root", "앱에 Root 부여");
        k(ar, it, pl, zh, ko, "Show system apps", "إظهار تطبيقات النظام", "Mostra app di sistema", "Pokaż aplikacje systemowe", "显示系统应用", "시스템 앱 표시");
        k(ar, it, pl, zh, ko, "Root control", "التحكم بالروت", "Controllo root", "Kontrola root", "Root 控制", "Root 제어");
        k(ar, it, pl, zh, ko, "This session", "هذه الجلسة", "Questa sessione", "Ta sesja", "本次会话", "이번 세션");
        k(ar, it, pl, zh, ko, "Session log", "سجل الجلسة", "Log sessione", "Dziennik sesji", "会话日志", "세션 로그");
        k(ar, it, pl, zh, ko, "Checking…", "جارٍ الفحص…", "Verifica…", "Sprawdzanie…", "检查中…", "확인 중…");
        k(ar, it, pl, zh, ko, "Search fixes", "ابحث في الإصلاحات", "Cerca correzioni", "Szukaj poprawek", "搜索修复", "수정 검색");
        k(ar, it, pl, zh, ko, "Are you sure?", "هل أنت متأكد؟", "Sei sicuro?", "Czy na pewno?", "确定吗？", "확실합니까?");
        k(ar, it, pl, zh, ko, "Guest session", "جلسة الضيف", "Sessione ospite", "Sesja gościa", "访客会话", "게스트 세션");
        k(ar, it, pl, zh, ko, "The guest's GsiBoot app has a small root daemon so it can return to the host, run diagnostics, and let you grant root to guest apps.", "تطبيق GsiBoot في الضيف لديه خادم روت صغير ليعود إلى المضيف ويشغّل التشخيص ويسمح بمنح الروت لتطبيقات الضيف.", "L'app GsiBoot dell'ospite ha un piccolo daemon root per tornare all'host, eseguire la diagnostica e concedere root alle app dell'ospite.", "Aplikacja GsiBoot w gościu ma mały demon root, aby wrócić do hosta, uruchamiać diagnostykę i przyznawać root aplikacjom gościa.", "访客中的 GsiBoot 应用带有一个小型 Root 守护进程，可返回主机、运行诊断并为访客应用授予 Root。", "게스트의 GsiBoot 앱에는 호스트로 돌아가고, 진단을 실행하고, 게스트 앱에 Root를 부여하는 작은 Root 데몬이 있습니다.");
        k(ar, it, pl, zh, ko, "Boot history", "سجل التشغيل", "Cronologia avvii", "Historia rozruchów", "启动历史", "부팅 기록");
        k(ar, it, pl, zh, ko, "Boot result", "نتيجة التشغيل", "Esito avvio", "Wynik rozruchu", "启动结果", "부팅 결과");
        k(ar, it, pl, zh, ko, "No boot result yet", "لا توجد نتيجة تشغيل بعد", "Nessun esito di avvio", "Brak wyniku rozruchu", "尚无启动结果", "아직 부팅 결과 없음");
        k(ar, it, pl, zh, ko, "Boot failed", "فشل التشغيل", "Avvio non riuscito", "Rozruch nie powiódł się", "启动失败", "부팅 실패");
        k(ar, it, pl, zh, ko, "Boot succeeded", "نجح التشغيل", "Avvio riuscito", "Rozruch powiódł się", "启动成功", "부팅 성공");
        k(ar, it, pl, zh, ko, "Guest returned to host", "عاد الضيف إلى المضيف", "Ospite tornato all'host", "Gość wrócił do hosta", "访客已返回主机", "게스트가 호스트로 복귀함");
        k(ar, it, pl, zh, ko, "Return gesture", "إيماءة العودة", "Gesto di ritorno", "Gest powrotu", "返回手势", "복귀 제스처");
        k(ar, it, pl, zh, ko, "Power + Vol Down for 5 seconds", "الطاقة + خفض الصوت لمدة 5 ثوانٍ", "Power + Volume giù per 5 secondi", "Power + Volume Down przez 5 sekund", "电源键 + 音量下键 5 秒", "전원 + 볼륨 다운 5초");
        k(ar, it, pl, zh, ko, "Low battery", "بطارية منخفضة", "Batteria scarica", "Niska bateria", "电量不足", "배터리 부족");
        k(ar, it, pl, zh, ko, "Overheating", "ارتفاع الحرارة", "Surriscaldamento", "Przegrzanie", "过热", "과열");
        k(ar, it, pl, zh, ko, "Guest zygote died", "مات zygote الضيف", "Zygote ospite terminato", "Zygote gościa zakończony", "访客 zygote 已停止", "게스트 zygote 종료");
        k(ar, it, pl, zh, ko, "Boot timed out", "انتهت مهلة التشغيل", "Timeout di avvio", "Przekroczono czas rozruchu", "启动超时", "부팅 시간 초과");
        k(ar, it, pl, zh, ko, "Create slot", "إنشاء فتحة", "Crea slot", "Utwórz slot", "创建槽位", "슬롯 만들기");
        k(ar, it, pl, zh, ko, "Activate slot", "تفعيل الفتحة", "Attiva slot", "Aktywuj slot", "启用槽位", "슬롯 활성화");
        k(ar, it, pl, zh, ko, "Save snapshot", "حفظ لقطة", "Salva istantanea", "Zapisz migawkę", "保存快照", "스냅샷 저장");
        k(ar, it, pl, zh, ko, "Drop snapshot", "حذف اللقطة", "Elimina istantanea", "Usuń migawkę", "删除快照", "스냅샷 삭제");
        k(ar, it, pl, zh, ko, "Export slot…", "تصدير الفتحة…", "Esporta slot…", "Eksportuj slot…", "导出槽位…", "슬롯 내보내기…");
        k(ar, it, pl, zh, ko, "Import slot…", "استيراد فتحة…", "Importa slot…", "Importuj slot…", "导入槽位…", "슬롯 가져오기…");
        k(ar, it, pl, zh, ko, "No guest slots yet", "لا توجد فتحات ضيف بعد", "Nessuno slot ospite", "Brak slotów gościa", "尚无访客槽位", "아직 게스트 슬롯 없음");
        k(ar, it, pl, zh, ko, "Staged", "مجهز", "Preparate", "Przygotowane", "已准备", "준비됨");
        k(ar, it, pl, zh, ko, "No apps staged", "لا توجد تطبيقات مجهزة", "Nessuna app preparata", "Brak przygotowanych aplikacji", "未准备应用", "준비된 앱 없음");
        k(ar, it, pl, zh, ko, "Resize", "تغيير الحجم", "Ridimensiona", "Zmień rozmiar", "调整大小", "크기 조정");
        k(ar, it, pl, zh, ko, "Grow by (GB)", "زد بمقدار (GB)", "Aumenta di (GB)", "Powiększ o (GB)", "增加 (GB)", "증가 (GB)");
        k(ar, it, pl, zh, ko, "No duplicates found", "لم يتم العثور على مكرر", "Nessun duplicato", "Nie znaleziono duplikatów", "未发现重复项", "중복 없음");
        k(ar, it, pl, zh, ko, "Auto-prune old transfers", "تنظيف النقل القديم تلقائيًا", "Pulisci i trasferimenti vecchi", "Automatycznie usuwaj stare transfery", "自动清理旧传输", "오래된 전송 자동 정리");
        k(ar, it, pl, zh, ko, "Queue", "قائمة الانتظار", "Coda", "Kolejka", "队列", "대기열");
        k(ar, it, pl, zh, ko, "Queued", "في الانتظار", "In coda", "W kolejce", "已排队", "대기 중");
        k(ar, it, pl, zh, ko, "Waiting for Wi-Fi", "بانتظار Wi-Fi", "In attesa di Wi-Fi", "Oczekiwanie na Wi-Fi", "等待 Wi-Fi", "Wi-Fi 대기 중");
        k(ar, it, pl, zh, ko, "Downloading…", "جارٍ التنزيل…", "Download…", "Pobieranie…", "正在下载…", "다운로드 중…");
        k(ar, it, pl, zh, ko, "Pause", "إيقاف مؤقت", "Pausa", "Pauza", "暂停", "일시정지");
        k(ar, it, pl, zh, ko, "Resume", "استئناف", "Riprendi", "Wznów", "继续", "재개");
        k(ar, it, pl, zh, ko, "No queued downloads", "لا توجد تنزيلات في الانتظار", "Nessun download in coda", "Brak pobrań w kolejce", "队列中没有下载", "대기 중인 다운로드 없음");
        k(ar, it, pl, zh, ko, "App injected into the guest at boot", "تُضاف التطبيقات إلى الضيف عند التشغيل", "App iniettate nell'ospite all'avvio", "Aplikacje wstrzykiwane do gościa przy starcie", "应用会在启动时注入访客", "부팅 시 게스트에 앱 주입");
        k(ar, it, pl, zh, ko, "Pending requests", "الطلبات المعلقة", "Richieste in sospeso", "Oczekujące żądania", "待处理请求", "대기 중인 요청");
        k(ar, it, pl, zh, ko, "No pending requests", "لا توجد طلبات معلقة", "Nessuna richiesta in sospeso", "Brak oczekujących żądań", "没有待处理请求", "대기 중인 요청 없음");
        k(ar, it, pl, zh, ko, "Expired", "منتهي الصلاحية", "Scaduto", "Wygasło", "已过期", "만료됨");
        k(ar, it, pl, zh, ko, "Grant root for how long?", "منح الروت لمدة كم؟", "Concedi root per quanto?", "Przyznaj root na jak długo?", "授予 Root 多长时间？", "Root를 얼마 동안 부여할까요?");
        k(ar, it, pl, zh, ko, "Request root", "طلب الروت", "Richiedi root", "Poproś o root", "请求 Root", "Root 요청");
        k(ar, it, pl, zh, ko, "Granted until", "ممنوح حتى", "Concesso fino a", "Przyznano do", "授予至", "부여 만료");
        k(ar, it, pl, zh, ko, "Done", "تم", "Fatto", "Gotowe", "完成", "완료");
        k(ar, it, pl, zh, ko, "Slot usage", "استخدام الفتحات", "Uso slot", "Użycie slotów", "槽位占用", "슬롯 사용량");
        k(ar, it, pl, zh, ko, "Snapshot saved", "تم حفظ اللقطة", "Istantanea salvata", "Zapisano migawkę", "快照已保存", "스냅샷 저장됨");
        k(ar, it, pl, zh, ko, "Snapshot restored", "تم استرجاع اللقطة", "Istantanea ripristinata", "Przywrócono migawkę", "快照已恢复", "스냅샷 복원됨");
        k(ar, it, pl, zh, ko, "No snapshot yet", "لا توجد لقطة بعد", "Nessuna istantanea", "Brak migawki", "尚无快照", "아직 스냅샷 없음");
        k(ar, it, pl, zh, ko, "All", "الكل", "Tutto", "Wszystko", "全部", "전체");
        k(ar, it, pl, zh, ko, "Profile", "الملف", "Profilo", "Profil", "配置", "프로필");
        k(ar, it, pl, zh, ko, "No boot history yet", "لا يوجد سجل تشغيل بعد", "Nessuna cronologia avvii", "Brak historii rozruchów", "尚无启动历史", "아직 부팅 기록 없음");
        k(ar, it, pl, zh, ko, "Recent attempts", "المحاولات الأخيرة", "Tentativi recenti", "Ostatnie próby", "最近尝试", "최근 시도");
        k(ar, it, pl, zh, ko, "Return gesture: hold Power + Volume Down for 5 seconds. The guest also returns automatically on low battery, overheating, or if its zygote dies.", "إيماءة العودة: استمر بالضغط على الطاقة + خفض الصوت لمدة 5 ثوانٍ. يعود الضيف أيضًا تلقائيًا عند انخفاض البطارية أو ارتفاع الحرارة أو إذا مات zygote.", "Gesto di ritorno: tieni premuti Power + Volume giù per 5 secondi. L'ospite torna anche automaticamente con batteria scarica, surriscaldamento o se muore lo zygote.", "Gest powrotu: przytrzymaj Power + Volume Down przez 5 sekund. Gość wraca też automatycznie przy niskiej baterii, przegrzaniu lub gdy zginie jego zygote.", "返回手势：同时按住电源键 + 音量下键 5 秒。低电量、过热或访客 zygote 停止时也会自动返回。", "복귀 제스처: 전원 + 볼륨 다운을 5초간 누르세요. 배터리 부족, 과열 또는 게스트 zygote가 종료되면 자동으로도 복귀합니다.");
        k(ar, it, pl, zh, ko, "A slot pairs a system image with its own userdata and optional snapshot. Activating a slot switches the whole guest setup.", "تربط الفتحة صورة نظام ببيانات مستخدم خاصة بها ولقطة اختيارية. يؤدي تفعيل الفتحة إلى تبديل إعداد الضيف بالكامل.", "Uno slot abbina un'immagine di sistema ai propri dati utente e a un'istantanea opzionale. Attivare uno slot cambia l'intera configurazione dell'ospite.", "Slot łączy obraz systemu z własnymi danymi użytkownika i opcjonalną migawką. Aktywacja slotu przełącza całą konfigurację gościa.", "槽位将系统镜像与其专属用户数据和可选快照配对。激活槽位会切换整个访客设置。", "슬롯은 시스템 이미지를 자체 사용자 데이터 및 선택적 스냅샷과 연결합니다. 슬롯을 활성화하면 게스트 설정 전체가 전환됩니다.");
        k(ar, it, pl, zh, ko, "slot", "فتحة", "slot", "slot", "槽位", "슬롯");
        k(ar, it, pl, zh, ko, "slots", "فتحات", "slot", "sloty", "槽位", "슬롯");
        k(ar, it, pl, zh, ko, "Paused", "متوقف مؤقتًا", "In pausa", "Wstrzymano", "已暂停", "일시정지됨");
        k(ar, it, pl, zh, ko, "Already queued", "في قائمة الانتظار بالفعل", "Già in coda", "Już w kolejce", "已在队列中", "이미 대기 중");
        k(ar, it, pl, zh, ko, "No audit entries yet", "لا توجد إدخالات تدقيق بعد", "Nessuna voce di controllo", "Brak wpisów audytu", "尚无审计记录", "아직 감사 항목 없음");
        k(ar, it, pl, zh, ko, "No denials recorded", "لم يتم تسجيل رفض", "Nessun rifiuto registrato", "Nie zapisano odmów", "尚无拒绝记录", "기록된 거부 없음");
        k(ar, it, pl, zh, ko, "Nothing here yet", "لا شيء هنا بعد", "Ancora nulla", "Jeszcze nic", "这里还没有内容", "아직 항목 없음");
        k(ar, it, pl, zh, ko, "No installed user apps found", "لم يتم العثور على تطبيقات مستخدم مثبتة", "Nessuna app utente installata", "Nie znaleziono aplikacji użytkownika", "未找到已安装的用户应用", "설치된 사용자 앱을 찾을 수 없음");
        k(ar, it, pl, zh, ko, "Choose host apps", "اختيار تطبيقات المضيف", "Scegli app host", "Wybierz aplikacje hosta", "选择主机应用", "호스트 앱 선택");
        k(ar, it, pl, zh, ko, "Pick installed host apps to copy into the guest at boot. Their APKs are staged on the host and installed by the guest package manager once it starts.", "اختر تطبيقات مثبتة على المضيف لنسخها إلى الضيف عند التشغيل. يتم تجهيز ملفات APK على المضيف وتثبيتها بواسطة مدير الحزم في الضيف عند بدئه.", "Scegli app installate sull'host da copiare nell'ospite all'avvio. Gli APK vengono preparati sull'host e installati dal gestore pacchetti dell'ospite all'avvio.", "Wybierz aplikacje zainstalowane na hoście, które zostaną skopiowane do gościa przy starcie. Ich APK są przygotowywane na hoście i instalowane przez menedżer pakietów gościa po uruchomieniu.", "选择要复制到访客中的主机应用。其 APK 会在主机上准备，并在访客启动后由访客包管理器安装。", "호스트에 설치된 앱을 선택해 부팅 시 게스트로 복사합니다. APK는 호스트에 준비되며 게스트 패키지 관리자가 시작 후 설치합니다.");
        k(ar, it, pl, zh, ko, "A slot pairs a system image with its own userdata and optional snapshot.", "تربط الفتحة صورة نظام ببيانات مستخدم خاصة بها ولقطة اختيارية.", "Uno slot abbina un'immagine di sistema ai propri dati utente e a un'istantanea opzionale.", "Slot łączy obraz systemu z własnymi danymi użytkownika i opcjonalną migawką.", "槽位将系统镜像与其专属用户数据和可选快照配对。", "슬롯은 시스템 이미지를 자체 사용자 데이터 및 선택적 스냅샷과 연결합니다.");
        k(ar, it, pl, zh, ko, "Save a snapshot of the active slot before booting", "احفظ لقطة للفتحة النشطة قبل التشغيل", "Salva un'istantanea dello slot attivo prima dell'avvio", "Zapisz migawkę aktywnego slotu przed uruchomieniem", "启动前保存当前槽位的快照", "부팅 전에 활성 슬롯의 스냅샷 저장");
        k(ar, it, pl, zh, ko, "Removes unfinished .part files older than 7 days", "يزيل ملفات .part غير المكتملة الأقدم من 7 أيام", "Rimuove i file .part incompleti più vecchi di 7 giorni", "Usuwa nieukończone pliki .part starsze niż 7 dni", "删除超过 7 天的未完成 .part 文件", "7일 이상 된 미완료 .part 파일 삭제");
        k(ar, it, pl, zh, ko, "Wait for Wi-Fi before starting the next download", "انتظر Wi-Fi قبل بدء التنزيل التالي", "Attendi il Wi-Fi prima del prossimo download", "Poczekaj na Wi-Fi przed następnym pobieraniem", "开始下一个下载前等待 Wi-Fi", "다음 다운로드 전에 Wi-Fi 대기");
        k(ar, it, pl, zh, ko, "Choose the language for GsiBoot. Arabic lays the interface out right to left. System language follows the phone.", "اختر لغة GsiBoot. تعرض العربية الواجهة من اليمين إلى اليسار. تتبع لغة النظام لغة الهاتف.", "Scegli la lingua di GsiBoot. L'arabo dispone l'interfaccia da destra a sinistra. La lingua di sistema segue il telefono.", "Wybierz język GsiBoot. Arabski układa interfejs od prawej do lewej. Język systemu podąża za telefonem.", "选择 GsiBoot 的语言。阿拉伯语界面从右到左排列。系统语言跟随手机设置。", "GsiBoot 언어를 선택하세요. 아랍어는 인터페이스를 오른쪽에서 왼쪽으로 배치합니다. 시스템 언어는 휴대폰 설정을 따릅니다.");
        k(ar, it, pl, zh, ko, "GSIBOOT",
                "GSIBOOT", "GSIBOOT", "GSIBOOT", "GSIBOOT", "GSIBOOT");
        k(ar, it, pl, zh, ko, "GSIBOOT GUEST",
                "GSIBOOT GUEST", "GSIBOOT GUEST", "GSIBOOT GUEST", "GSIBOOT GUEST", "GSIBOOT GUEST");
        k(ar, it, pl, zh, ko, "ROOT",
                "الروت", "ROOT", "ROOT", "ROOT", "ROOT");
        k(ar, it, pl, zh, ko, "STORAGE",
                "التخزين", "ARCHIVIAZIONE", "PAMIĘĆ", "存储", "저장공간");
        k(ar, it, pl, zh, ko, "DOWNLOADS",
                "التنزيلات", "DOWNLOAD", "POBIERANIE", "下载", "다운로드");
        k(ar, it, pl, zh, ko, "PATCHES",
                "التصحيحات", "CORREZIONI", "POPRAWKI", "修复", "수정");
        k(ar, it, pl, zh, ko, "SETUP",
                "الإعداد", "CONFIGURAZIONE", "KONFIGURACJA", "设置", "설정");
        k(ar, it, pl, zh, ko, "Download complete",
                "اكتمل التنزيل", "Download completato", "Pobieranie zakończone", "下载完成", "다운로드 완료");
        k(ar, it, pl, zh, ko, "Language saved",
                "تم حفظ اللغة", "Lingua salvata", "Zapisano język", "语言已保存", "언어 저장됨");
        k(ar, it, pl, zh, ko, "None yet",
                "لا شيء بعد", "Ancora nulla", "Jeszcze nic", "暂无", "아직 없음");
        k(ar, it, pl, zh, ko, "unknown",
                "غير معروف", "sconosciuto", "nieznane", "未知", "알 수 없음");
        k(ar, it, pl, zh, ko, "unknown date",
                "تاريخ غير معروف", "data sconosciuta", "nieznana data", "未知日期", "알 수 없는 날짜");
        k(ar, it, pl, zh, ko, "none",
                "لا يوجد", "nessuno", "brak", "无", "없음");
        k(ar, it, pl, zh, ko, "Activity log",
                "سجل النشاط", "Registro attività", "Dziennik aktywności", "活动日志", "활동 로그");
        k(ar, it, pl, zh, ko, "Log copied",
                "تم نسخ السجل", "Log copiato", "Skopiowano dziennik", "日志已复制", "로그 복사됨");
        k(ar, it, pl, zh, ko, "Logs",
                "السجلات", "Log", "Logi", "日志", "로그");
        k(ar, it, pl, zh, ko, "Options",
                "الخيارات", "Opzioni", "Opcje", "选项", "옵션");
        k(ar, it, pl, zh, ko, "Run another Android beside your host, with nothing flashed.",
                "شغّل أندرويدًا آخر إلى جانب نظامك دون تثبيت أي شيء.", "Esegui un altro Android accanto all'host, senza flashare nulla.", "Uruchom inny Android obok hosta, bez niczego flashowania.", "在主机旁运行另一个 Android，无需刷写任何内容。", "호스트 옆에서 아무것도 플래시하지 않고 다른 Android를 실행합니다.");
        k(ar, it, pl, zh, ko, "System image",
                "صورة النظام", "Immagine di sistema", "Obraz systemu", "系统镜像", "시스템 이미지");
        k(ar, it, pl, zh, ko, "Userdata",
                "بيانات المستخدم", "Dati utente", "Dane użytkownika", "用户数据", "사용자 데이터");
        k(ar, it, pl, zh, ko, "Runs the bundled LSPrivilege exploit (CVE-2026-43499) to give GsiBoot temporary root. It only works on kernels with a bundled profile, lasts until reboot, and leaves SELinux permissive. No other app gets root and no KernelSU/APatch manager is installed.",
                "يشغّل استغلال LSPrivilege المرفق (CVE-2026-43499) لمنح GsiBoot روتًا مؤقتًا. يعمل فقط مع النوى التي لديها ملف تعريف مرفق، ويستمر حتى إعادة التشغيل، ويترك SELinux متساهلًا. لا يحصل تطبيق آخر على الروت ولا يُثبَّت مدير KernelSU/APatch.", "Esegue l'exploit LSPrivilege incluso (CVE-2026-43499) per dare a GsiBoot il root temporaneo. Funziona solo su kernel con un profilo incluso, dura fino al riavvio e lascia SELinux permissivo. Nessun'altra app ottiene root e non viene installato alcun manager KernelSU/APatch.", "Uruchamia dołączony exploit LSPrivilege (CVE-2026-43499), aby dać GsiBoot tymczasowy root. Działa tylko na jądrach z dołączonym profilem, trwa do ponownego uruchomienia i pozostawia SELinux w trybie permisywnym. Żadna inna aplikacja nie dostaje roota ani nie jest instalowany menedżer KernelSU/APatch.", "运行内置的 LSPrivilege 漏洞利用（CVE-2026-43499）为 GsiBoot 提供临时 Root。仅支持带内置配置文件的内核，重启后失效，并使 SELinux 保持宽容。其他应用不会获得 Root，也不会安装 KernelSU/APatch 管理器。", "GsiBoot에 임시 Root를 부여하기 위해 내장된 LSPrivilege 익스플로잇(CVE-2026-43499)을 실행합니다. 내장 프로필이 있는 커널에서만 작동하고 재부팅 시 사라지며 SELinux를 허용 상태로 둡니다. 다른 앱은 Root를 얻지 못하고 KernelSU/APatch 관리자도 설치되지 않습니다.");
        k(ar, it, pl, zh, ko, "Temporary root uses the LSPrivilege kernel exploit; it only fits supported kernels and is cleared by a reboot.",
                "يستخدم الروت المؤقت استغلال نواة LSPrivilege؛ يناسب النوى المدعومة فقط ويزول عند إعادة التشغيل.", "Il root temporaneo usa l'exploit del kernel LSPrivilege; funziona solo con kernel supportati e viene rimosso al riavvio.", "Tymczasowy root korzysta z exploitu jądra LSPrivilege; pasuje tylko do obsługiwanych jąder i znika po ponownym uruchomieniu.", "临时 Root 使用 LSPrivilege 内核漏洞，仅适用于受支持的内核，重启后清除。", "임시 Root는 LSPrivilege 커널 익스플로잇을 사용하며 지원되는 커널에만 맞고 재부팅 시 초기화됩니다.");
        k(ar, it, pl, zh, ko, "Lets the guest see the host's /data/media",
                "يتيح للضيف رؤية /data/media الخاص بالمضيف", "Consente all'ospite di vedere /data/media dell'host", "Pozwala gościowi widzieć /data/media hosta", "允许访客查看主机的 /data/media", "게스트가 호스트의 /data/media를 볼 수 있게 합니다");
        k(ar, it, pl, zh, ko, "On: permissive for the whole session. Off: rootd takes u:r:kernel:s0 and SELinux switches to enforcing after it starts. Enforcing can block guest apps; if the guest does not boot, return to the host and turn it back on.",
                "تشغيل: متساهل طوال الجلسة. إيقاف: يأخذ rootd سياق u:r:kernel:s0 ويتحول SELinux إلى فرض الأحكام بعد بدئه. قد يمنع الفرض تطبيقات الضيف؛ إذا لم يقلع الضيف فعد إلى المضيف وأعد تشغيله.", "Attivo: permissivo per l'intera sessione. Spento: rootd assume u:r:kernel:s0 e SELinux passa a enforcing dopo l'avvio. Enforcing può bloccare le app dell'ospite; se l'ospite non si avvia, torna all'host e riattivalo.", "Wł.: permisywny przez całą sesję. Wył.: rootd przyjmuje u:r:kernel:s0, a SELinux przechodzi w tryb wymuszania po starcie. Wymuszanie może blokować aplikacje gościa; jeśli gość się nie uruchomi, wróć do hosta i włącz ponownie.", "开启：整个会话保持宽容。关闭：rootd 启动后采用 u:r:kernel:s0，SELinux 切换为强制模式。强制模式可能阻止访客应用；如果访客无法启动，请返回主机并重新开启。", "켜짐: 세션 전체에서 허용. 꺼짐: rootd가 u:r:kernel:s0을 사용하고 시작 후 SELinux가 강제 모드로 전환됩니다. 강제 모드는 게스트 앱을 막을 수 있으며 게스트가 부팅되지 않으면 호스트로 돌아가 다시 켜세요.");
        k(ar, it, pl, zh, ko, "Back to the host if the guest is not up after (seconds)",
                "العودة إلى المضيف إذا لم يبدأ الضيف بعد (بالثواني)", "Torna all'host se l'ospite non è attivo dopo (secondi)", "Powrót do hosta, jeśli gość nie wstanie po (sekundach)", "若访客在此时间后仍未启动则返回主机（秒）", "게스트가 이 시간(초) 후에도 켜지지 않으면 호스트로 복귀");
        k(ar, it, pl, zh, ko, "Save the image, userdata, fixes and options together. Loading a profile switches the whole guest in one tap.",
                "احفظ الصورة وبيانات المستخدم والإصلاحات والخيارات معًا. تحميل الملف يبدّل إعداد الضيف بالكامل بلمسة واحدة.", "Salva immagine, dati utente, correzioni e opzioni insieme. Caricare un profilo cambia l'intero ospite con un tocco.", "Zapisz obraz, dane użytkownika, poprawki i opcje razem. Wczytanie profilu przełącza całego gościa jednym dotknięciem.", "一起保存镜像、用户数据、修复和选项。加载配置文件即可一键切换整个访客设置。", "이미지, 사용자 데이터, 수정 및 옵션을 함께 저장합니다. 프로필을 불러오면 한 번의 탭으로 게스트 전체가 전환됩니다.");
        k(ar, it, pl, zh, ko, "Saved boot profile",
                "ملف التشغيل المحفوظ", "Profilo di avvio salvato", "Zapisany profil rozruchu", "已保存的启动配置", "저장된 부팅 프로필");
        k(ar, it, pl, zh, ko, "Boot profile name",
                "اسم ملف التشغيل", "Nome del profilo di avvio", "Nazwa profilu rozruchu", "启动配置名称", "부팅 프로필 이름");
        k(ar, it, pl, zh, ko, "Boot profile saved",
                "تم حفظ ملف التشغيل", "Profilo di avvio salvato", "Zapisano profil rozruchu", "启动配置已保存", "부팅 프로필 저장됨");
        k(ar, it, pl, zh, ko, "Save a profile first",
                "احفظ ملفًا أولًا", "Salva prima un profilo", "Najpierw zapisz profil", "请先保存配置", "먼저 프로필을 저장하세요");
        k(ar, it, pl, zh, ko, "Profile updated",
                "تم تحديث الملف", "Profilo aggiornato", "Zaktualizowano profil", "配置已更新", "프로필 업데이트됨");
        k(ar, it, pl, zh, ko, "Delete the boot profile \"%s\"? Images and userdata are kept.",
                "حذف ملف التشغيل \"%s\"؟ يتم الاحتفاظ بالصور وبيانات المستخدم.", "Eliminare il profilo di avvio \"%s\"? Immagini e dati utente vengono mantenuti.", "Usunąć profil rozruchu \"%s\"? Obrazy i dane użytkownika zostaną zachowane.", "删除启动配置“%s”？镜像和用户数据会保留。", "부팅 프로필 \"%s\"을(를) 삭제할까요? 이미지와 사용자 데이터는 유지됩니다.");
        k(ar, it, pl, zh, ko, "The last boot is saved automatically as \"Last boot\". A successful boot is marked when the guest reaches its home screen.",
                "يُحفظ آخر تشغيل تلقائيًا باسم \"Last boot\". يُعلَّم التشغيل الناجح عندما يصل الضيف إلى شاشته الرئيسية.", "L'ultimo avvio viene salvato automaticamente come \"Last boot\". Un avvio riuscito viene segnato quando l'ospite raggiunge la schermata iniziale.", "Ostatni rozruch jest zapisywany automatycznie jako \"Last boot\". Udany rozruch jest oznaczany, gdy gość dotrze do ekranu głównego.", "上次启动会自动保存为“Last boot”。当访客进入主屏幕时会标记为启动成功。", "마지막 부팅은 자동으로 \"Last boot\"로 저장됩니다. 게스트가 홈 화면에 도달하면 성공한 부팅으로 표시됩니다.");
        k(ar, it, pl, zh, ko, "Guest slot",
                "فتحة الضيف", "Slot ospite", "Slot gościa", "访客槽位", "게스트 슬롯");
        k(ar, it, pl, zh, ko, "New slot name",
                "اسم الفتحة الجديدة", "Nome del nuovo slot", "Nazwa nowego slotu", "新槽位名称", "새 슬롯 이름");
        k(ar, it, pl, zh, ko, "Restore the snapshot over this slot's userdata?",
                "استعادة اللقطة فوق بيانات مستخدم هذه الفتحة؟", "Ripristinare l'istantanea sui dati utente di questo slot?", "Przywrócić migawkę na dane użytkownika tego slotu?", "用快照覆盖此槽位的用户数据吗？", "이 슬롯의 사용자 데이터에 스냅샷을 복원할까요?");
        k(ar, it, pl, zh, ko, "Name for the cloned slot",
                "اسم الفتحة المستنسخة", "Nome per lo slot clonato", "Nazwa sklonowanego slotu", "克隆槽位名称", "복제된 슬롯 이름");
        k(ar, it, pl, zh, ko, "Erase this slot's userdata and snapshot?",
                "مسح بيانات مستخدم هذه الفتحة ولقطتها؟", "Cancellare i dati utente e l'istantanea di questo slot?", "Wymazać dane użytkownika i migawkę tego slotu?", "清除此槽位的用户数据和快照吗？", "이 슬롯의 사용자 데이터와 스냅샷을 지울까요?");
        k(ar, it, pl, zh, ko, "Delete this slot, its userdata and its snapshot?",
                "حذف هذه الفتحة وبيانات مستخدمها ولقطتها؟", "Eliminare questo slot, i suoi dati utente e la sua istantanea?", "Usunąć ten slot, jego dane użytkownika i migawkę?", "删除此槽位及其用户数据和快照吗？", "이 슬롯과 사용자 데이터, 스냅샷을 삭제할까요?");
        k(ar, it, pl, zh, ko, "Remove all staged host apps?",
                "إزالة كل تطبيقات المضيف المجهزة؟", "Rimuovere tutte le app host preparate?", "Usunąć wszystkie przygotowane aplikacje hosta?", "移除所有已准备的主机应用吗？", "준비된 호스트 앱을 모두 제거할까요?");
        k(ar, it, pl, zh, ko, "No slot selected",
                "لم يتم اختيار فتحة", "Nessuno slot selezionato", "Nie wybrano slotu", "未选择槽位", "선택된 슬롯 없음");
        k(ar, it, pl, zh, ko, "Remove unfinished downloads, .part files and the app cache? Finished images and userdata are kept.",
                "إزالة التنزيلات غير المكتملة وملفات .part وذاكرة التطبيق المؤقتة؟ يتم الاحتفاظ بالصور وبيانات المستخدم المكتملة.", "Rimuovere download non finiti, file .part e cache dell'app? Immagini e dati utente completati vengono mantenuti.", "Usunąć niedokończone pobrania, pliki .part i pamięć podręczną aplikacji? Ukończone obrazy i dane użytkownika zostaną zachowane.", "移除未完成的下载、.part 文件和应用缓存吗？已完成的镜像和用户数据会保留。", "완료되지 않은 다운로드, .part 파일 및 앱 캐시를 삭제할까요? 완료된 이미지와 사용자 데이터는 유지됩니다.");
        k(ar, it, pl, zh, ko, "The image store is /data/local/tmp/gsiboot. Free space is checked before downloads, imports and new partitions.",
                "مخزن الصور هو /data/local/tmp/gsiboot. يتم فحص المساحة الحرة قبل التنزيلات والاستيراد والأقسام الجديدة.", "L'archivio immagini è /data/local/tmp/gsiboot. Lo spazio libero viene controllato prima di download, importazioni e nuove partizioni.", "Magazyn obrazów to /data/local/tmp/gsiboot. Wolne miejsce jest sprawdzane przed pobraniami, importami i nowymi partycjami.", "镜像存储位于 /data/local/tmp/gsiboot。下载、导入和新建分区前都会检查可用空间。", "이미지 저장소는 /data/local/tmp/gsiboot입니다. 다운로드, 가져오기, 새 파티션 전에 여유 공간을 확인합니다.");
        k(ar, it, pl, zh, ko, "Rename image",
                "إعادة تسمية الصورة", "Rinomina immagine", "Zmień nazwę obrazu", "重命名镜像", "이미지 이름 변경");
        k(ar, it, pl, zh, ko, "Delete the selected system image file?",
                "حذف ملف صورة النظام المحددة؟", "Eliminare il file immagine di sistema selezionato?", "Usunąć wybrany plik obrazu systemu?", "删除所选系统镜像文件吗？", "선택한 시스템 이미지 파일을 삭제할까요?");
        k(ar, it, pl, zh, ko, "Each guest keeps its apps, accounts and settings in its own file. Your phone's real data is never touched.",
                "يحتفظ كل ضيف بتطبيقاته وحساباته وإعداداته في ملفه الخاص. لا تُمس بيانات هاتفك الحقيقية أبدًا.", "Ogni ospite conserva app, account e impostazioni nel proprio file. I dati reali del telefono non vengono mai toccati.", "Każdy gość trzyma swoje aplikacje, konta i ustawienia we własnym pliku. Prawdziwe dane telefonu nigdy nie są dotykane.", "每个访客都在自己的文件中保存应用、账户和设置。手机的真实数据绝不会被改动。", "각 게스트는 앱, 계정 및 설정을 자체 파일에 보관합니다. 휴대폰의 실제 데이터는 절대 건드리지 않습니다.");
        k(ar, it, pl, zh, ko, "Userdata partition",
                "قسم بيانات المستخدم", "Partizione dati utente", "Partycja danych użytkownika", "用户数据分区", "사용자 데이터 파티션");
        k(ar, it, pl, zh, ko, "Size of a new partition",
                "حجم القسم الجديد", "Dimensione di una nuova partizione", "Rozmiar nowej partycji", "新分区大小", "새 파티션 크기");
        k(ar, it, pl, zh, ko, "Gigabytes, stored sparse",
                "غيغابايت، تُخزَّن بشكل متفرق", "Gigabyte, archiviati in modo sparso", "Gigabajty, zapisywane rzadko", "GB，稀疏存储", "GB, 스파스로 저장");
        k(ar, it, pl, zh, ko, "Name of the new partition",
                "اسم القسم الجديد", "Nome della nuova partizione", "Nazwa nowej partycji", "新分区名称", "새 파티션 이름");
        k(ar, it, pl, zh, ko, "Erase the selected partition and create it fresh? Your phone's real data is not touched.",
                "مسح القسم المحدد وإنشاؤه من جديد؟ لا تُمس بيانات هاتفك الحقيقية.", "Cancellare la partizione selezionata e ricrearla? I dati reali del telefono non vengono toccati.", "Wymazać wybraną partycję i utworzyć ją od nowa? Prawdziwe dane telefonu nie są dotykane.", "擦除所选分区并重新创建吗？手机的真实数据不会被改动。", "선택한 파티션을 지우고 새로 만들까요? 휴대폰의 실제 데이터는 건드리지 않습니다.");
        k(ar, it, pl, zh, ko, "Rename partition",
                "إعادة تسمية القسم", "Rinomina partizione", "Zmień nazwę partycji", "重命名分区", "파티션 이름 변경");
        k(ar, it, pl, zh, ko, "Delete the selected userdata partition? All its apps, accounts and settings are erased and the space is freed. Your phone's real data and the system images are not touched.",
                "حذف قسم بيانات المستخدم المحدد؟ تُمسح كل تطبيقاته وحساباته وإعداداته وتُحرَّر المساحة. لا تُمس بيانات هاتفك الحقيقية وصور النظام.", "Eliminare la partizione dati utente selezionata? Tutte le sue app, account e impostazioni vengono cancellate e lo spazio liberato. I dati reali del telefono e le immagini di sistema non vengono toccati.", "Usunąć wybraną partycję danych użytkownika? Wszystkie jej aplikacje, konta i ustawienia zostaną wyszczyszczone, a miejsce zwolnione. Prawdziwe dane telefonu i obrazy systemu nie są dotykane.", "删除所选用户数据分区吗？其中的所有应用、账户和设置都会被擦除并释放空间。手机的真实数据和系统镜像不会被改动。", "선택한 사용자 데이터 파티션을 삭제할까요? 모든 앱, 계정, 설정이 지워지고 공간이 확보됩니다. 휴대폰의 실제 데이터와 시스템 이미지는 건드리지 않습니다.");
        k(ar, it, pl, zh, ko, "Back up the selected userdata to a compressed archive inside the image store. Restoring replaces the partition file; the guest must be returned to the host first.",
                "انسخ بيانات المستخدم المحددة احتياطيًا إلى أرشيف مضغوط داخل مخزن الصور. الاستعادة تستبدل ملف القسم؛ يجب إعادة الضيف إلى المضيف أولًا.", "Esegui il backup dei dati utente selezionati in un archivio compresso nell'archivio immagini. Il ripristino sostituisce il file della partizione; l'ospite deve prima tornare all'host.", "Utwórz kopię wybranych danych użytkownika w skompresowanym archiwum w magazynie obrazów. Przywracanie zastępuje plik partycji; gość musi najpierw wrócić do hosta.", "将所选用户数据备份为镜像存储中的压缩归档。恢复会替换分区文件；必须先将访客返回主机。", "선택한 사용자 데이터를 이미지 저장소 안의 압축 아카이브로 백업합니다. 복원은 파티션 파일을 교체하며, 먼저 게스트를 호스트로 돌려보내야 합니다.");
        k(ar, it, pl, zh, ko, "Backup archive",
                "أرشيف النسخة الاحتياطية", "Archivio di backup", "Archiwum kopii", "备份归档", "백업 아카이브");
        k(ar, it, pl, zh, ko, "No backup selected",
                "لم يتم اختيار نسخة احتياطية", "Nessun backup selezionato", "Nie wybrano kopii", "未选择备份", "선택된 백업 없음");
        k(ar, it, pl, zh, ko, "Restore '%s' over the selected userdata? The current partition file is replaced.",
                "استعادة '%s' فوق بيانات المستخدم المحددة؟ سيتم استبدال ملف القسم الحالي.", "Ripristinare '%s' sui dati utente selezionati? Il file della partizione attuale viene sostituito.", "Przywrócić '%s' na wybrane dane użytkownika? Bieżący plik partycji zostanie zastąpiony.", "用“%s”覆盖所选用户数据吗？当前分区文件将被替换。", "선택한 사용자 데이터에 '%s'을(를) 복원할까요? 현재 파티션 파일이 교체됩니다.");
        k(ar, it, pl, zh, ko, "Restore '%s' over the selected userdata?",
                "استعادة '%s' فوق بيانات المستخدم المحددة؟", "Ripristinare '%s' sui dati utente selezionati?", "Przywrócić '%s' na wybrane dane użytkownika?", "用“%s”覆盖所选用户数据吗？", "선택한 사용자 데이터에 '%s'을(를) 복원할까요?");
        k(ar, it, pl, zh, ko, "Delete backup",
                "حذف النسخة الاحتياطية", "Elimina backup", "Usuń kopię", "删除备份", "백업 삭제");
        k(ar, it, pl, zh, ko, "Delete backup '%s'?",
                "حذف النسخة الاحتياطية '%s'؟", "Eliminare il backup '%s'?", "Usunąć kopię '%s'?", "删除备份“%s”吗？", "백업 '%s'을(를) 삭제할까요?");
        k(ar, it, pl, zh, ko, "Backup",
                "نسخ احتياطي", "Backup", "Kopia", "备份", "백업");
        k(ar, it, pl, zh, ko, "Use",
                "استخدام", "Usa", "Użyj", "使用", "사용");
        k(ar, it, pl, zh, ko, "Replace one file inside the guest with your own patched jar, apk or library.",
                "استبدل ملفًا واحدًا داخل الضيف بملف jar أو apk أو مكتبة معدّلة خاصة بك.", "Sostituisci un file nell'ospite con il tuo jar, apk o libreria modificati.", "Zastąp jeden plik w gościu własnym zmodyfikowanym jar, apk lub biblioteką.", "用自己的已修补 jar、apk 或库替换访客中的一个文件。", "게스트 안의 파일 하나를 직접 수정한 jar, apk 또는 라이브러리로 교체합니다.");
        k(ar, it, pl, zh, ko, "Add file",
                "إضافة ملف", "Aggiungi file", "Dodaj plik", "添加文件", "파일 추가");
        k(ar, it, pl, zh, ko, "Clear all",
                "مسح الكل", "Cancella tutto", "Wyczyść wszystko", "全部清除", "모두 지우기");
        k(ar, it, pl, zh, ko, "Back up userdata '%s'? This reads the whole partition and can take a few minutes.",
                "نسخ بيانات المستخدم '%s' احتياطيًا؟ يقرأ هذا القسم كاملًا وقد يستغرق دقائق.", "Eseguire il backup dei dati utente '%s'? Legge l'intera partizione e può richiedere alcuni minuti.", "Utworzyć kopię danych użytkownika '%s'? Odczytuje całą partycję i może zająć kilka minut.", "备份用户数据“%s”吗？这会读取整个分区，可能需要几分钟。", "사용자 데이터 '%s'을(를) 백업할까요? 전체 파티션을 읽으며 몇 분 걸릴 수 있습니다.");
        k(ar, it, pl, zh, ko, "Back up userdata '%s'? This can take a few minutes.",
                "نسخ بيانات المستخدم '%s' احتياطيًا؟ قد يستغرق هذا دقائق.", "Eseguire il backup dei dati utente '%s'? Può richiedere alcuni minuti.", "Utworzyć kopię danych użytkownika '%s'? Może to zająć kilka minut.", "备份用户数据“%s”吗？可能需要几分钟。", "사용자 데이터 '%s'을(를) 백업할까요? 몇 분 걸릴 수 있습니다.");
        k(ar, it, pl, zh, ko, "Resize userdata '%s' offline. The guest must be returned to the host first.",
                "تغيير حجم بيانات المستخدم '%s' دون اتصال. يجب إعادة الضيف إلى المضيف أولًا.", "Ridimensiona i dati utente '%s' offline. L'ospite deve prima tornare all'host.", "Zmień rozmiar danych użytkownika '%s' offline. Gość musi najpierw wrócić do hosta.", "离线调整用户数据“%s”的大小。必须先将访客返回主机。", "사용자 데이터 '%s'의 크기를 오프라인으로 조정합니다. 먼저 게스트를 호스트로 돌려보내야 합니다.");
        k(ar, it, pl, zh, ko, "Select a userdata partition first",
                "اختر قسم بيانات المستخدم أولًا", "Seleziona prima una partizione dati utente", "Najpierw wybierz partycję danych użytkownika", "请先选择用户数据分区", "먼저 사용자 데이터 파티션을 선택하세요");
        k(ar, it, pl, zh, ko, "Enter a whole number of gigabytes",
                "أدخل عددًا صحيحًا من الغيغابايت", "Inserisci un numero intero di gigabyte", "Wprowadź całkowitą liczbę gigabajtów", "请输入整数 GB", "정수 GB를 입력하세요");
        k(ar, it, pl, zh, ko, "Enter a positive number",
                "أدخل عددًا موجبًا", "Inserisci un numero positivo", "Wprowadź liczbę dodatnią", "请输入正数", "양수를 입력하세요");
        k(ar, it, pl, zh, ko, "Delete image '%s'? Boot profiles that use it will need another image.",
                "حذف الصورة '%s'؟ ستحتاج ملفات التشغيل التي تستخدمها إلى صورة أخرى.", "Eliminare l'immagine '%s'? I profili di avvio che la usano richiederanno un'altra immagine.", "Usunąć obraz '%s'? Profile rozruchu, które go używają, będą wymagały innego obrazu.", "删除镜像“%s”吗？使用它的启动配置将需要另一个镜像。", "이미지 '%s'을(를) 삭제할까요? 이를 사용하는 부팅 프로필에는 다른 이미지가 필요합니다.");
        k(ar, it, pl, zh, ko, "Delete userdata '%s'? All apps and accounts in it are erased.",
                "حذف بيانات المستخدم '%s'؟ تُمسح كل التطبيقات والحسابات فيها.", "Eliminare i dati utente '%s'? Tutte le app e gli account in essi vengono cancellati.", "Usunąć dane użytkownika '%s'? Wszystkie aplikacje i konta w nich zostaną usunięte.", "删除用户数据“%s”吗？其中的所有应用和账户都会被擦除。", "사용자 데이터 '%s'을(를) 삭제할까요? 포함된 모든 앱과 계정이 지워집니다.");
        k(ar, it, pl, zh, ko, "GSI catalog",
                "كتالوج GSI", "Catalogo GSI", "Katalog GSI", "GSI 目录", "GSI 카탈로그");
        k(ar, it, pl, zh, ko, "Download a system image directly on the phone. The default list comes from the gsi-sources repository; you can add your own sources.json.",
                "نزّل صورة نظام مباشرة على الهاتف. القائمة الافتراضية تأتي من مستودع gsi-sources؛ يمكنك إضافة ملف sources.json خاص بك.", "Scarica un'immagine di sistema direttamente sul telefono. L'elenco predefinito proviene dal repository gsi-sources; puoi aggiungere il tuo sources.json.", "Pobierz obraz systemu bezpośrednio na telefon. Domyślna lista pochodzi z repozytorium gsi-sources; możesz dodać własny sources.json.", "直接在手机上系统镜像。默认列表来自 gsi-sources 仓库；你可以添加自己的 sources.json。", "휴대폰에서 직접 시스템 이미지를 다운로드합니다. 기본 목록은 gsi-sources 저장소에서 제공되며 직접 sources.json을 추가할 수 있습니다.");
        k(ar, it, pl, zh, ko, "Add source URL…",
                "إضافة عنوان URL لمصدر…", "Aggiungi URL sorgente…", "Dodaj adres URL źródła…", "添加来源 URL…", "소스 URL 추가…");
        k(ar, it, pl, zh, ko, "Import sources.json…",
                "استيراد sources.json…", "Importa sources.json…", "Importuj sources.json…", "导入 sources.json…", "sources.json 가져오기…");
        k(ar, it, pl, zh, ko, "No download is running",
                "لا يوجد تنزيل قيد التشغيل", "Nessun download in corso", "Żadne pobieranie nie trwa", "没有正在运行的下载", "진행 중인 다운로드 없음");
        k(ar, it, pl, zh, ko, "Cancelling…",
                "جارٍ الإلغاء…", "Annullamento…", "Anulowanie…", "正在取消…", "취소 중…");
        k(ar, it, pl, zh, ko, "The official default is github.com/Raed3300/gsi-sources. Custom sources can be a URL or a local JSON file.",
                "الافتراضي الرسمي هو github.com/Raed3300/gsi-sources. يمكن أن تكون المصادر المخصصة عنوان URL أو ملف JSON محليًا.", "Il default ufficiale è github.com/Raed3300/gsi-sources. Le sorgenti personalizzate possono essere un URL o un file JSON locale.", "Oficjalny domyślny to github.com/Raed3300/gsi-sources. Własne źródła mogą być adresem URL lub lokalnym plikiem JSON.", "官方默认来源是 github.com/Raed3300/gsi-sources。自定义来源可以是 URL 或本地 JSON 文件。", "공식 기본값은 github.com/Raed3300/gsi-sources입니다. 사용자 지정 소스는 URL 또는 로컬 JSON 파일일 수 있습니다.");
        k(ar, it, pl, zh, ko, "Remove every queued download and cancel the active one?",
                "إزالة كل التنزيلات الموجودة في قائمة الانتظار وإلغاء التنزيل النشط؟", "Rimuovere ogni download in coda e annullare quello attivo?", "Usunąć wszystkie pobrania z kolejki i anulować aktywne?", "移除队列中的所有下载并取消当前下载吗？", "대기 중인 모든 다운로드를 제거하고 활성 다운로드를 취소할까요?");
        k(ar, it, pl, zh, ko, "Loading catalog…",
                "جارٍ تحميل الكتالوج…", "Caricamento catalogo…", "Ładowanie katalogu…", "正在加载目录…", "카탈로그 불러오는 중…");
        k(ar, it, pl, zh, ko, "Loading sources…",
                "جارٍ تحميل المصادر…", "Caricamento sorgenti…", "Ładowanie źródeł…", "正在加载来源…", "소스 불러오는 중…");
        k(ar, it, pl, zh, ko, "Search Android version, variant, source…",
                "ابحث عن إصدار أندرويد أو النوع أو المصدر…", "Cerca versione Android, variante, sorgente…", "Szukaj wersji Androida, wariantu, źródła…", "搜索 Android 版本、变体、来源…", "Android 버전, 변형, 소스 검색…");
        k(ar, it, pl, zh, ko, "Only entries with a published SHA-256",
                "فقط الإدخالات التي لها SHA-256 منشور", "Solo voci con un SHA-256 pubblicato", "Tylko wpisy z opublikowanym SHA-256", "仅显示已发布 SHA-256 的条目", "게시된 SHA-256이 있는 항목만");
        k(ar, it, pl, zh, ko, "local JSON",
                "JSON محلي", "JSON locale", "lokalny JSON", "本地 JSON", "로컬 JSON");
        k(ar, it, pl, zh, ko, "Source name",
                "اسم المصدر", "Nome sorgente", "Nazwa źródła", "来源名称", "소스 이름");
        k(ar, it, pl, zh, ko, "Add GSI source",
                "إضافة مصدر GSI", "Aggiungi sorgente GSI", "Dodaj źródło GSI", "添加 GSI 来源", "GSI 소스 추가");
        k(ar, it, pl, zh, ko, "Source URL must start with http:// or https://",
                "يجب أن يبدأ عنوان URL للمصدر بـ http:// أو https://", "L'URL della sorgente deve iniziare con http:// o https://", "Adres URL źródła musi zaczynać się od http:// lub https://", "来源 URL 必须以 http:// 或 https:// 开头", "소스 URL은 http:// 또는 https://로 시작해야 합니다");
        k(ar, it, pl, zh, ko, "Checking source…",
                "جارٍ فحص المصدر…", "Verifica sorgente…", "Sprawdzanie źródła…", "正在检查来源…", "소스 확인 중…");
        k(ar, it, pl, zh, ko, "Source rejected: %s",
                "تم رفض المصدر: %s", "Sorgente rifiutata: %s", "Źródło odrzucone: %s", "来源被拒绝：%s", "소스 거부됨: %s");
        k(ar, it, pl, zh, ko, "%d images added",
                "تمت إضافة %d صورة", "Aggiunte %d immagini", "Dodano %d obrazów", "已添加 %d 个镜像", "%d개 이미지 추가됨");
        k(ar, it, pl, zh, ko, "Could not load: %s",
                "تعذر التحميل: %s", "Impossibile caricare: %s", "Nie udało się wczytać: %s", "无法加载：%s", "불러올 수 없음: %s");
        k(ar, it, pl, zh, ko, "No images in these sources.",
                "لا توجد صور في هذه المصادر.", "Nessuna immagine in queste sorgenti.", "Brak obrazów w tych źródłach.", "这些来源中没有镜像。", "이 소스에 이미지가 없습니다.");
        k(ar, it, pl, zh, ko, "%d images from %d source(s)",
                "%d صورة من %d مصدر", "%d immagini da %d sorgente/i", "%d obrazów z %d źródeł", "来自 %d 个来源的 %d 个镜像", "%d개 소스에서 %d개 이미지");
        k(ar, it, pl, zh, ko, " · some sources failed: %s",
                " · فشلت بعض المصادر: %s", " · alcune sorgenti non riuscite: %s", " · некоторые источники не сработали: %s", " · 部分来源失败：%s", " · 일부 소스 실패: %s");
        k(ar, it, pl, zh, ko, "Download %s?",
                "تنزيل %s؟", "Scaricare %s?", "Pobrać %s?", "下载“%s”吗？", "%s을(를) 다운로드할까요?");
        k(ar, it, pl, zh, ko, "Download size: %s. The download and extraction need free space in the app cache and image store.",
                "حجم التنزيل: %s. يحتاج التنزيل والاستخراج إلى مساحة حرة في ذاكرة التطبيق المؤقتة ومخزن الصور.", "Dimensione download: %s. Download ed estrazione richiedono spazio libero nella cache dell'app e nell'archivio immagini.", "Rozmiar pobierania: %s. Pobieranie i rozpakowanie wymagają wolnego miejsca w pamięci podręcznej aplikacji i magazynie obrazów.", "下载大小：%s。下载和解压需要应用缓存和镜像存储中有可用空间。", "다운로드 크기: %s. 다운로드와 압축 해제에는 앱 캐시와 이미지 저장소의 여유 공간이 필요합니다.");
        k(ar, it, pl, zh, ko, "Free space is checked before the download starts.",
                "يتم فحص المساحة الحرة قبل بدء التنزيل.", "Lo spazio libero viene controllato prima dell'inizio del download.", "Wolne miejsce jest sprawdzane przed rozpoczęciem pobierania.", "下载开始前会检查可用空间。", "다운로드 시작 전에 여유 공간을 확인합니다.");
        k(ar, it, pl, zh, ko, "The image is written to GsiBoot's private system-image store, not to your phone's system partition.",
                "تُكتب الصورة في مخزن صور النظام الخاص بـ GsiBoot، وليس في قسم نظام هاتفك.", "L'immagine viene scritta nell'archivio immagini di sistema privato di GsiBoot, non nella partizione di sistema del telefono.", "Obraz jest zapisywany w prywatnym magazynie obrazów systemu GsiBoot, a nie na partycji systemowej telefonu.", "镜像会写入 GsiBoot 的私有系统镜像存储，而不是手机的系统分区。", "이미지는 휴대폰의 시스템 파티션이 아닌 GsiBoot의 비공개 시스템 이미지 저장소에 기록됩니다.");
        k(ar, it, pl, zh, ko, "Queued: %s",
                "في الانتظار: %s", "In coda: %s", "W kolejce: %s", "已排队：%s", "대기 중: %s");
        k(ar, it, pl, zh, ko, "No images loaded yet.",
                "لم يتم تحميل صور بعد.", "Nessuna immagine caricata.", "Nie wczytano jeszcze obrazów.", "尚未加载任何镜像。", "아직 불러온 이미지가 없습니다.");
        k(ar, it, pl, zh, ko, "No images match this search.",
                "لا توجد صور تطابق هذا البحث.", "Nessuna immagine corrisponde alla ricerca.", "Żaden obraz nie pasuje do wyszukiwania.", "没有符合此搜索的镜像。", "이 검색과 일치하는 이미지가 없습니다.");
        k(ar, it, pl, zh, ko, "mirrors",
                "نسخ مرآة", "mirror", "mirrory", "镜像源", "미러");
        k(ar, it, pl, zh, ko, "unverified",
                "غير موثق", "non verificato", "niezweryfikowany", "未验证", "확인되지 않음");
        k(ar, it, pl, zh, ko, "Choose how GsiBoot gets root, install the runtime tools, and prepare Shizuku.",
                "اختر كيف يحصل GsiBoot على الروت، وثبّت الأدوات المطلوبة، وجهّز Shizuku.", "Scegli come GsiBoot ottiene root, installa gli strumenti e prepara Shizuku.", "Wybierz, jak GsiBoot uzyskuje root, zainstaluj narzędzia i przygotuj Shizuku.", "选择 GsiBoot 获取 Root 的方式、安装运行时工具并准备 Shizuku。", "GsiBoot의 Root 획득 방식을 선택하고 런타임 도구를 설치하며 Shizuku를 준비합니다.");
        k(ar, it, pl, zh, ko, "Material 3 uses wallpaper colours and expressive shapes. MiuiX uses the HyperOS blue accent, flatter cards and fixed rounded buttons. The choice applies to this device.",
                "يستخدم Material 3 ألوان الخلفية وأشكالًا معبّرة. يستخدم MiuiX لون HyperOS الأزرق وبطاقات مسطحة وأزرارًا دائرية ثابتة. ينطبق الاختيار على هذا الجهاز.", "Material 3 usa i colori dello sfondo e forme espressive. MiuiX usa l'accento blu di HyperOS, schede più piatte e pulsanti arrotondati fissi. La scelta si applica a questo dispositivo.", "Material 3 używa kolorów tapety i wyrazistych kształtów. MiuiX używa niebieskiego akcentu HyperOS, płaskich kart i stałych zaokrąglonych przycisków. Wybór dotyczy tego urządzenia.", "Material 3 使用壁纸颜色和富有表现力的形状。MiuiX 使用 HyperOS 蓝色强调色、更扁平卡片和固定圆角按钮。选择适用于此设备。", "Material 3는 배경화면 색상과 표현력 있는 모양을 사용합니다. MiuiX는 HyperOS 파란색 강조색, 평평한 카드, 고정 둥근 버튼을 사용합니다. 선택은 이 기기에 적용됩니다.");
        k(ar, it, pl, zh, ko, "Automatic uses the LSPrivilege temporary root when its socket is active, then falls back to su. Root manager always uses su (Magisk, KernelSU or APatch). Temporary root never falls back to su.",
                "يستخدم التلقائي الروت المؤقت LSPrivilege عندما يكون مقبسه نشطًا ثم يرجع إلى su. مدير الروت يستخدم su دائمًا (Magisk أو KernelSU أو APatch). لا يرجع الروت المؤقت إلى su أبدًا.", "Automatico usa il root temporaneo LSPrivilege quando il suo socket è attivo, poi ripiega su su. Gestore root usa sempre su (Magisk, KernelSU o APatch). Il root temporaneo non ripiega mai su su.", "Automatyczny używa tymczasowego roota LSPrivilege, gdy jego gniazdo jest aktywne, a potem wraca do su. Menedżer roota zawsze używa su (Magisk, KernelSU lub APatch). Tymczasowy root nigdy nie wraca do su.", "自动模式在 LSPrivilege 临时 Root 套接字活跃时使用它，否则回退到 su。Root 管理器始终使用 su（Magisk、KernelSU 或 APatch）。临时 Root 永不回退到 su。", "자동은 LSPrivilege 임시 Root 소켓이 활성화되어 있으면 이를 사용하고, 아니면 su로 폴백합니다. Root 관리자는 항상 su(Magisk, KernelSU 또는 APatch)를 사용합니다. 임시 Root는 su로 폴백하지 않습니다.");
        k(ar, it, pl, zh, ko, "Temporary root leaves SELinux permissive until a full reboot. Reboot when you are done.",
                "يترك الروت المؤقت SELinux متساهلًا حتى إعادة تشغيل كاملة. أعد التشغيل عند الانتهاء.", "Il root temporaneo lascia SELinux permissivo fino a un riavvio completo. Riavvia quando hai finito.", "Tymczasowy root pozostawia SELinux w trybie permisywnym do pełnego ponownego uruchomienia. Zrestartuj po zakończeniu.", "临时 Root 会使 SELinux 保持宽容直到完全重启。完成后请重启。", "임시 Root는 완전히 재부팅할 때까지 SELinux를 허용 상태로 둡니다. 완료 후 재부팅하세요.");
        k(ar, it, pl, zh, ko, "Root has not been tested yet.",
                "لم يتم اختبار الروت بعد.", "Il root non è ancora stato testato.", "Root nie został jeszcze przetestowany.", "尚未测试 Root。", "Root가 아직 테스트되지 않았습니다.");
        k(ar, it, pl, zh, ko, "GsiBoot downloads a static ARM64 BusyBox from the busybox-static project. It provides losetup, nsenter, mke2fs and the other applets the guest scripts need when no root manager is installed.",
                "ينزّل GsiBoot نسخة BusyBox ARM64 ثابتة من مشروع busybox-static. توفر losetup وnsenter وmke2fs وغيرها من الأدوات التي تحتاجها سكربتات الضيف عند عدم تثبيت مدير روت.", "GsiBoot scarica una BusyBox ARM64 statica dal progetto busybox-static. Fornisce losetup, nsenter, mke2fs e gli altri applet necessari agli script dell'ospite quando non è installato un gestore root.", "GsiBoot pobiera statyczny ARM64 BusyBox z projektu busybox-static. Zapewnia losetup, nsenter, mke2fs i inne aplety potrzebne skryptom gościa, gdy nie ma menedżera roota.", "GsiBoot 从 busybox-static 项目下载静态 ARM64 BusyBox。它提供访客脚本在未安装 Root 管理器时所需的 losetup、nsenter、mke2fs 等工具。", "GsiBoot는 busybox-static 프로젝트에서 정적 ARM64 BusyBox를 다운로드합니다. Root 관리자가 없을 때 게스트 스크립트에 필요한 losetup, nsenter, mke2fs 등의 애플릿을 제공합니다.");
        k(ar, it, pl, zh, ko, "Download / reinstall BusyBox",
                "تنزيل / إعادة تثبيت BusyBox", "Scarica / reinstalla BusyBox", "Pobierz / zainstaluj ponownie BusyBox", "下载 / 重新安装 BusyBox", "BusyBox 다운로드 / 재설치");
        k(ar, it, pl, zh, ko, "Shizuku is optional and cannot replace root for booting a guest. It is useful for granting ADB-level access to setup tools without a PC cable.",
                "Shizuku اختياري ولا يمكنه استبدال الروت لتشغيل ضيف. يفيد لمنح أدوات الإعداد صلاحيات بمستوى ADB دون كابل حاسوب.", "Shizuku è opzionale e non può sostituire root per avviare un ospite. È utile per concedere accesso di livello ADB agli strumenti di configurazione senza cavo PC.", "Shizuku jest opcjonalny i nie może zastąpić roota przy uruchamianiu gościa. Przydaje się do przyznawania narzędziom konfiguracyjnym dostępu na poziomie ADB bez kabla PC.", "Shizuku 是可选的，不能代替 Root 来启动访客。它可用于在没有电脑线缆的情况下为设置工具授予 ADB 级访问权限。", "Shizuku는 선택 사항이며 게스트 부팅용 Root를 대체할 수 없습니다. PC 케이블 없이 설정 도구에 ADB 수준 접근을 부여하는 데 유용합니다.");
        k(ar, it, pl, zh, ko, "Get Shizuku",
                "الحصول على Shizuku", "Ottieni Shizuku", "Pobierz Shizuku", "获取 Shizuku", "Shizuku 받기");
        k(ar, it, pl, zh, ko, "Open Shizuku",
                "فتح Shizuku", "Apri Shizuku", "Otwórz Shizuku", "打开 Shizuku", "Shizuku 열기");
        k(ar, it, pl, zh, ko, "Check again",
                "فحص مرة أخرى", "Controlla di nuovo", "Sprawdź ponownie", "再次检查", "다시 확인");
        k(ar, it, pl, zh, ko, "Setup help",
                "مساعدة الإعداد", "Aiuto configurazione", "Pomoc konfiguracji", "设置帮助", "설정 도움말");
        k(ar, it, pl, zh, ko, "Shizuku is installed",
                "تم تثبيت Shizuku", "Shizuku è installato", "Shizuku jest zainstalowany", "已安装 Shizuku", "Shizuku가 설치됨");
        k(ar, it, pl, zh, ko, "Shizuku is not installed",
                "لم يتم تثبيت Shizuku", "Shizuku non è installato", "Shizuku nie jest zainstalowany", "未安装 Shizuku", "Shizuku가 설치되지 않음");
        k(ar, it, pl, zh, ko, "Shizuku is installed.",
                "تم تثبيت Shizuku.", "Shizuku è installato.", "Shizuku jest zainstalowany.", "已安装 Shizuku。", "Shizuku가 설치되었습니다.");
        k(ar, it, pl, zh, ko, "Shizuku is not installed.",
                "لم يتم تثبيت Shizuku.", "Shizuku non è installato.", "Shizuku nie jest zainstalowany.", "未安装 Shizuku。", "Shizuku가 설치되지 않았습니다.");
        k(ar, it, pl, zh, ko, "Install Shizuku first",
                "ثبّت Shizuku أولًا", "Installa prima Shizuku", "Najpierw zainstaluj Shizuku", "请先安装 Shizuku", "먼저 Shizuku를 설치하세요");
        k(ar, it, pl, zh, ko, "BusyBox is available",
                "BusyBox متاحة", "BusyBox è disponibile", "BusyBox jest dostępny", "BusyBox 可用", "BusyBox 사용 가능");
        k(ar, it, pl, zh, ko, "BusyBox is available at %s",
                "BusyBox متاحة في %s", "BusyBox è disponibile in %s", "BusyBox jest dostępny w %s", "BusyBox 位于 %s", "BusyBox 위치: %s");
        k(ar, it, pl, zh, ko, "BusyBox is available (from the root manager)",
                "BusyBox متاحة (من مدير الروت)", "BusyBox è disponibile (dal gestore root)", "BusyBox jest dostępny (od menedżera roota)", "BusyBox 可用（来自 Root 管理器）", "BusyBox 사용 가능 (Root 관리자 제공)");
        k(ar, it, pl, zh, ko, "Not installed yet. Use the button below to download it.",
                "لم يتم التثبيت بعد. استخدم الزر أدناه لتنزيله.", "Non ancora installato. Usa il pulsante sotto per scaricarlo.", "Jeszcze nie zainstalowano. Użyj przycisku poniżej, aby go pobrać.", "尚未安装。请使用下方按钮下载。", "아직 설치되지 않았습니다. 아래 버튼으로 다운로드하세요.");
        k(ar, it, pl, zh, ko, "GsiBoot checks the GitHub releases page and never downloads or installs an APK by itself.",
                "يفحص GsiBoot صفحة إصدارات GitHub ولا ينزّل أو يثبّت أي APK بنفسه.", "GsiBoot controlla la pagina delle release di GitHub e non scarica né installa mai un APK da solo.", "GsiBoot sprawdza stronę wydań GitHub i nigdy sam nie pobiera ani nie instaluje APK.", "GsiBoot 会检查 GitHub 发布页面，绝不会自行下载或安装 APK。", "GsiBoot는 GitHub 릴리스 페이지를 확인하며 스스로 APK를 다운로드하거나 설치하지 않습니다.");
        k(ar, it, pl, zh, ko, "Check for updates",
                "التحقق من التحديثات", "Controlla aggiornamenti", "Sprawdź aktualizacje", "检查更新", "업데이트 확인");
        k(ar, it, pl, zh, ko, "Releases",
                "الإصدارات", "Release", "Wydania", "发布版本", "릴리스");
        k(ar, it, pl, zh, ko, "Setup guide",
                "دليل الإعداد", "Guida alla configurazione", "Przewodnik konfiguracji", "设置指南", "설정 안내");
        k(ar, it, pl, zh, ko, "Shizuku (optional)",
                "Shizuku (اختياري)", "Shizuku (opzionale)", "Shizuku (opcjonalnie)", "Shizuku（可选）", "Shizuku (선택 사항)");
        k(ar, it, pl, zh, ko, "Shizuku is optional tooling and does not grant root or boot a guest. GsiBoot still needs Magisk/KernelSU/APatch or its LSPrivilege temporary root.\n\n1. Install Shizuku from the official site.\n\n2. Enable Developer options → Wireless debugging.\n\n3. Open Shizuku and choose \"Start via Wireless debugging\", or connect USB and run:\nadb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n4. Grant Shizuku to apps that ask for it.",
                "Shizuku أداة اختيارية ولا يمنح الروت ولا يشغّل ضيفًا. ما زال GsiBoot يحتاج Magisk/KernelSU/APatch أو روت LSPrivilege المؤقت.\n\n1. ثبّت Shizuku من الموقع الرسمي.\n\n2. فعّل خيارات المطوّر ← تصحيح أخطاء لاسلكي.\n\n3. افتح Shizuku واختر \"Start via Wireless debugging\"، أو وصّل USB وشغّل:\nadb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n4. امنح Shizuku للتطبيقات التي تطلبه.", "Shizuku è uno strumento opzionale e non concede root né avvia un ospite. GsiBoot ha comunque bisogno di Magisk/KernelSU/APatch o del suo root temporaneo LSPrivilege.\n\n1. Installa Shizuku dal sito ufficiale.\n\n2. Abilita Opzioni sviluppatore → Debug wireless.\n\n3. Apri Shizuku e scegli \"Start via Wireless debugging\", oppure collega USB ed esegui:\nadb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n4. Concedi Shizuku alle app che lo richiedono.", "Shizuku to opcjonalne narzędzie i nie daje roota ani nie uruchamia gościa. GsiBoot nadal potrzebuje Magisk/KernelSU/APatch lub tymczasowego roota LSPrivilege.\n\n1. Zainstaluj Shizuku z oficjalnej strony.\n\n2. Włącz Opcje programisty → Debugowanie bezprzewodowe.\n\n3. Otwórz Shizuku i wybierz \"Start via Wireless debugging\" lub podłącz USB i uruchom:\nadb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n4. Przyznaj Shizuku aplikacjom, które o to poproszą.", "Shizuku 是可选工具，不会授予 Root 或启动访客。GsiBoot 仍然需要 Magisk/KernelSU/APatch 或其 LSPrivilege 临时 Root。\n\n1. 从官方网站安装 Shizuku。\n\n2. 启用开发者选项 → 无线调试。\n\n3. 打开 Shizuku 并选择“通过无线调试启动”，或连接 USB 并运行：\nadb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n4. 向请求的应⽤授予 Shizuku。", "Shizuku는 선택적 도구이며 Root를 부여하거나 게스트를 부팅하지 않습니다. GsiBoot에는 여전히 Magisk/KernelSU/APatch 또는 LSPrivilege 임시 Root가 필요합니다.\n\n1. 공식 사이트에서 Shizuku를 설치합니다.\n\n2. 개발자 옵션 → 무선 디버깅을 켭니다.\n\n3. Shizuku를 열고 \"Start via Wireless debugging\"을 선택하거나 USB를 연결해 실행합니다:\nadb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh\n\n4. Shizuku를 요청하는 앱에 권한을 부여합니다.");
        k(ar, it, pl, zh, ko, "Open site",
                "فتح الموقع", "Apri sito", "Otwórz stronę", "打开网站", "사이트 열기");
        k(ar, it, pl, zh, ko, "No browser available",
                "لا يوجد متصفح متاح", "Nessun browser disponibile", "Brak przeglądarki", "没有可用的浏览器", "사용 가능한 브라우저 없음");
        k(ar, it, pl, zh, ko, "Choose what is applied when the guest boots. With none selected it boots completely stock.",
                "اختر ما يُطبَّق عند تشغيل الضيف. عند عدم اختيار شيء يبدأ الضيف بنظام أصلي بالكامل.", "Scegli cosa viene applicato all'avvio dell'ospite. Con nulla selezionato si avvia completamente stock.", "Wybierz, co jest stosowane przy starcie gościa. Bez wyboru uruchamia się całkowicie standardowo.", "选择访客启动时应用的内容。未选择任何项时完全以原生状态启动。", "게스트 부팅 시 적용할 항목을 선택합니다. 아무것도 선택하지 않으면 완전히 순정 상태로 부팅합니다.");
        k(ar, it, pl, zh, ko, "A ready-made set for one phone and image. Tap to select it.",
                "مجموعة جاهزة لهاتف وصورة واحدة. اضغط لاختيارها.", "Un set pronto per un telefono e un'immagine. Tocca per selezionarlo.", "Gotowy zestaw dla jednego telefonu i obrazu. Dotknij, aby wybrać.", "针对某一手机和镜像的预设组合。点击即可选择。", "특정 휴대폰과 이미지용으로 준비된 세트입니다. 탭하여 선택하세요.");
        k(ar, it, pl, zh, ko, "Saved profile",
                "الملف المحفوظ", "Profilo salvato", "Zapisany profil", "已保存的配置", "저장된 프로필");
        k(ar, it, pl, zh, ko, "Profile name",
                "اسم الملف", "Nome del profilo", "Nazwa profilu", "配置名称", "프로필 이름");
        k(ar, it, pl, zh, ko, "Save your custom patch sets to a file, or import patch sets made on another device.",
                "احفظ مجموعات التصحيحات المخصصة في ملف، أو استورد مجموعات منشأة على جهاز آخر.", "Salva i tuoi set di patch in un file o importa set creati su un altro dispositivo.", "Zapisz własne zestawy poprawek w pliku lub zaimportuj zestawy z innego urządzenia.", "将自定义补丁集保存到文件，或导入在其他设备上制作的补丁集。", "사용자 지정 패치 세트를 파일로 저장하거나 다른 기기에서 만든 패치 세트를 가져옵니다.");
        k(ar, it, pl, zh, ko, "Export to file…",
                "تصدير إلى ملف…", "Esporta su file…", "Eksportuj do pliku…", "导出到文件…", "파일로 내보내기…");
        k(ar, it, pl, zh, ko, "Import from file…",
                "استيراد من ملف…", "Importa da file…", "Importuj z pliku…", "从文件导入…", "파일에서 가져오기…");
        k(ar, it, pl, zh, ko, "Remove the source \"%s\"?",
                "إزالة المصدر \"%s\"؟", "Rimuovere la sorgente \"%s\"?", "Usunąć źródło \"%s\"?", "移除来源“%s”吗？", "소스 \"%s\"을(를) 제거할까요?");
        k(ar, it, pl, zh, ko, "Select some patches first",
                "اختر بعض التصحيحات أولًا", "Seleziona prima alcune patch", "Najpierw wybierz kilka poprawek", "请先选择一些补丁", "먼저 패치를 선택하세요");
        k(ar, it, pl, zh, ko, " patch profile",
                " ملف تصحيحات", " profilo di patch", " profil poprawek", " 个补丁配置", "개 패치 프로필");
        k(ar, it, pl, zh, ko, " patch profiles",
                " ملفات تصحيحات", " profili di patch", " profile poprawek", " 个补丁配置", "개 패치 프로필");
        k(ar, it, pl, zh, ko, "No boot profiles yet. Save the current setup to make switching guests one tap.",
                "لا توجد ملفات تشغيل بعد. احفظ الإعداد الحالي لجعل تبديل الضيوف بلمسة واحدة.", "Nessun profilo di avvio. Salva la configurazione attuale per cambiare ospite con un tocco.", "Brak profili rozruchu. Zapisz bieżącą konfigurację, aby przełączać gości jednym dotknięciem.", "尚无启动配置。保存当前设置即可一键切换访客。", "아직 부팅 프로필이 없습니다. 현재 설정을 저장하면 한 번의 탭으로 게스트를 전환할 수 있습니다.");
        k(ar, it, pl, zh, ko, "Not marked successful yet",
                "لم يُعلَّم ناجحًا بعد", "Non ancora segnato come riuscito", "Jeszcze nie oznaczono jako udany", "尚未标记为成功", "아직 성공으로 표시되지 않음");
        k(ar, it, pl, zh, ko, "No boot profile selected",
                "لم يتم اختيار ملف تشغيل", "Nessun profilo di avvio selezionato", "Nie wybrano profilu rozruchu", "未选择启动配置", "선택된 부팅 프로필 없음");
        k(ar, it, pl, zh, ko, "Loaded %s",
                "تم تحميل %s", "Caricato %s", "Wczytano %s", "已加载 %s", "%s 불러옴");
        k(ar, it, pl, zh, ko, "Last successful boot: %s",
                "آخر تشغيل ناجح: %s", "Ultimo avvio riuscito: %s", "Ostatnie udane uruchomienie: %s", "上次成功启动：%s", "마지막 성공 부팅: %s");
        k(ar, it, pl, zh, ko, "Tap Get temporary root to run the bundled LSPrivilege exploit, or grant KernelSU superuser.",
                "اضغط الحصول على روت مؤقت لتشغيل استغلال LSPrivilege المرفق، أو امنح صلاحية superuser في KernelSU.", "Tocca Ottieni root temporaneo per eseguire l'exploit LSPrivilege incluso, o concedi superuser a KernelSU.", "Dotknij Uzyskaj tymczasowy root, aby uruchomić dołączony exploit LSPrivilege, lub przyznaj superuser KernelSU.", "点击“获取临时 Root”运行内置 LSPrivilege 漏洞利用，或向 KernelSU 授予超级用户权限。", "임시 Root 받기를 눌러 내장 LSPrivilege 익스플로잇을 실행하거나 KernelSU 슈퍼유저를 부여하세요.");
        k(ar, it, pl, zh, ko, "No LSPrivilege profile for this kernel. Use KernelSU/APatch, or import a matching profile.",
                "لا يوجد ملف LSPrivilege لهذه النواة. استخدم KernelSU/APatch أو استورد ملفًا مطابقًا.", "Nessun profilo LSPrivilege per questo kernel. Usa KernelSU/APatch o importa un profilo corrispondente.", "Brak profilu LSPrivilege dla tego jądra. Użyj KernelSU/APatch lub zaimportuj pasujący profil.", "此内核没有 LSPrivilege 配置文件。请使用 KernelSU/APatch，或导入匹配的配置文件。", "이 커널에 LSPrivilege 프로필이 없습니다. KernelSU/APatch를 사용하거나 일치하는 프로필을 가져오세요.");
        k(ar, it, pl, zh, ko, "Tap Return to host when you are done.",
                "اضغط العودة إلى المضيف عند الانتهاء.", "Tocca Torna all'host quando hai finito.", "Dotknij Wróć do hosta po zakończeniu.", "完成后点击“返回主机”。", "완료되면 호스트로 돌아가기를 누르세요.");
        k(ar, it, pl, zh, ko, "Upload a system image in Library to get started.",
                "ارفع صورة نظام في المكتبة للبدء.", "Carica un'immagine di sistema in Libreria per iniziare.", "Prześlij obraz systemu w Bibliotece, aby zacząć.", "在资料库上传系统镜像以开始。", "시작하려면 라이브러리에서 시스템 이미지를 업로드하세요.");
        k(ar, it, pl, zh, ko, "OK (temporary)",
                "موافق (مؤقت)", "OK (temporaneo)", "OK (tymczasowy)", "正常（临时）", "확인 (임시)");
        k(ar, it, pl, zh, ko, "Not available",
                "غير متاح", "Non disponibile", "Niedostępne", "不可用", "사용할 수 없음");
        k(ar, it, pl, zh, ko, "OK · %s",
                "موافق · %s", "OK · %s", "OK · %s", "正常 · %s", "확인 · %s");
        k(ar, it, pl, zh, ko, "Unknown",
                "غير معروف", "Sconosciuto", "Nieznane", "未知", "알 수 없음");
        k(ar, it, pl, zh, ko, "Guest exited",
                "خرج الضيف", "L'ospite è uscito", "Gość zakończył działanie", "访客已退出", "게스트 종료됨");
        k(ar, it, pl, zh, ko, "Prepare failed",
                "فشل التحضير", "Preparazione non riuscita", "Przygotowanie nie powiodło się", "准备失败", "준비 실패");
        k(ar, it, pl, zh, ko, "The guest's zygote stopped. Check the guest zygote log and try another image, a clean userdata slot, or less aggressive fixes.",
                "توقف zygote الضيف. افحص سجل zygote للضيف وجرّب صورة أخرى أو فتحة بيانات مستخدم نظيفة أو إصلاحات أقل.", "Lo zygote dell'ospite si è fermato. Controlla il log dello zygote dell'ospite e prova un'altra immagine, dati utente puliti o correzioni meno aggressive.", "Zygote gościa zatrzymał się. Sprawdź dziennik zygote gościa i spróbuj innego obrazu, czystych danych użytkownika lub mniej agresywnych poprawek.", "访客 zygote 已停止。请检查访客 zygote 日志，并尝试另一个镜像、干净的用户数据槽位或较温和的修复。", "게스트 zygote가 중지되었습니다. 게스트 zygote 로그를 확인하고 다른 이미지, 깨끗한 사용자 데이터 슬롯 또는 덜 공격적인 수정을 시도하세요.");
        k(ar, it, pl, zh, ko, "The guest launcher exited before its UI appeared. Look at switch.log and prepare.log; the image may be incompatible or incomplete.",
                "خرج مشغّل الضيف قبل ظهور واجهته. راجع switch.log وprepare.log؛ قد تكون الصورة غير متوافقة أو غير مكتملة.", "Il launcher dell'ospite è uscito prima della comparsa dell'interfaccia. Controlla switch.log e prepare.log; l'immagine potrebbe essere incompatibile o incompleta.", "Launcher gościa zakończył się przed pojawieniem się interfejsu. Sprawdź switch.log i prepare.log; obraz może być niekompatybilny lub niekompletny.", "访客启动器在界面出现前退出。请查看 switch.log 和 prepare.log；镜像可能不兼容或不完整。", "게스트 런처가 UI가 나타나기 전에 종료되었습니다. switch.log와 prepare.log를 확인하세요. 이미지가 호환되지 않거나 불완전할 수 있습니다.");
        k(ar, it, pl, zh, ko, "The guest did not show a window in time. Try a longer safety timeout, another image, or verify the image file.",
                "لم يُظهر الضيف نافذة في الوقت المحدد. جرّب مهلة أمان أطول أو صورة أخرى أو تحقق من ملف الصورة.", "L'ospite non ha mostrato una finestra in tempo. Prova un timeout di sicurezza più lungo, un'altra immagine o verifica il file immagine.", "Gość nie pokazał okna na czas. Spróbuj dłuższego limitu czasu, innego obrazu lub zweryfikuj plik obrazu.", "访客未及时显示窗口。请尝试更长的安全超时、另一个镜像或校验镜像文件。", "게스트가 제시간에 창을 표시하지 않았습니다. 더 긴 안전 시간 제한, 다른 이미지를 시도하거나 이미지 파일을 확인하세요.");
        k(ar, it, pl, zh, ko, "The guest was returned to protect the phone. Let it cool down and avoid heavy background work or fixes that keep the CPU busy.",
                "أُعيد الضيف لحماية الهاتف. اتركه يبرد وتجنب العمل الخلفي الثقيل أو الإصلاحات التي تشغل المعالج.", "L'ospite è stato riportato all'host per proteggere il telefono. Lascialo raffreddare ed evita lavoro pesante in background o correzioni che tengono occupata la CPU.", "Gość został przywrócony, aby chronić telefon. Pozwól mu ostygnąć i unikaj ciężkiej pracy w tle lub poprawek obciążających CPU.", "为保护手机，访客已返回主机。请让手机降温，并避免繁重的后台任务或使 CPU 繁忙的修复。", "휴대폰을 보호하기 위해 게스트를 호스트로 복귀시켰습니다. 열을 식히고 과도한 백그라운드 작업이나 CPU를 계속 사용하는 수정을 피하세요.");
        k(ar, it, pl, zh, ko, "The battery was too low to keep the guest running. Charge the phone and try again.",
                "كانت البطارية منخفضة جدًا لإبقاء الضيف قيد التشغيل. اشحن الهاتف وحاول مرة أخرى.", "La batteria era troppo scarica per mantenere attivo l'ospite. Carica il telefono e riprova.", "Bateria była zbyt niska, aby utrzymać działanie gościa. Naładuj telefon i spróbuj ponownie.", "电量过低，无法继续运行访客。请充电后重试。", "배터리가 너무 부족해 게스트를 계속 실행할 수 없었습니다. 충전 후 다시 시도하세요.");
        k(ar, it, pl, zh, ko, "Returned by holding Power + Volume Down for 5 seconds.",
                "تمت العودة بالضغط على الطاقة + خفض الصوت لمدة 5 ثوانٍ.", "Ritornato tenendo premuti Power + Volume giù per 5 secondi.", "Powrót przez przytrzymanie Power + Volume Down przez 5 sekund.", "通过按住电源键 + 音量下键 5 秒返回。", "전원 + 볼륨 다운을 5초간 눌러 복귀했습니다.");
        k(ar, it, pl, zh, ko, "Mounting the guest failed before it started. Reboot the phone and check the storage manager for leftover or corrupt files.",
                "فشل تركيب الضيف قبل بدئه. أعد تشغيل الهاتف وافحص مدير التخزين بحثًا عن ملفات متبقية أو تالفة.", "Il montaggio dell'ospite è fallito prima dell'avvio. Riavvia il telefono e controlla nella gestione archiviazione file residui o danneggiati.", "Montowanie gościa nie powiodło się przed startem. Zrestartuj telefon i sprawdź menedżer pamięci pod kątem pozostałości lub uszkodzonych plików.", "访客在启动前挂载失败。请重启手机并在存储管理中检查残留或损坏的文件。", "게스트가 시작되기 전 마운트에 실패했습니다. 휴대폰을 재부팅하고 저장공간 관리에서 남은 파일이나 손상된 파일을 확인하세요.");
        k(ar, it, pl, zh, ko, "No boot result has been recorded yet.",
                "لم يتم تسجيل نتيجة تشغيل بعد.", "Nessun esito di avvio registrato.", "Nie zapisano jeszcze wyniku rozruchu.", "尚未记录启动结果。", "아직 기록된 부팅 결과가 없습니다.");
        k(ar, it, pl, zh, ko, "Profile: %s",
                "الملف: %s", "Profilo: %s", "Profil: %s", "配置：%s", "프로필: %s");
        k(ar, it, pl, zh, ko, "Time: %s",
                "الوقت: %s", "Ora: %s", "Czas: %s", "时间：%s", "시간: %s");
        k(ar, it, pl, zh, ko, "This copy of GsiBoot runs inside the guest Android.",
                "تعمل هذه النسخة من GsiBoot داخل أندرويد الضيف.", "Questa copia di GsiBoot gira dentro l'Android ospite.", "Ta kopia GsiBoot działa wewnątrz Androida gościa.", "此 GsiBoot 副本运行在访客 Android 中。", "이 GsiBoot 사본은 게스트 Android 안에서 실행됩니다.");
        k(ar, it, pl, zh, ko, "Use Return to host when you are done. The host Android comes back in place; nothing is flashed and the guest keeps its data.",
                "استخدم العودة إلى المضيف عند الانتهاء. يعود أندرويد المضيف كما كان؛ لا يُثبَّت شيء ويحتفظ الضيف ببياناته.", "Usa Torna all'host quando hai finito. L'Android host torna al suo posto; nulla viene flasharo e l'ospite conserva i suoi dati.", "Użyj Wróć do hosta po zakończeniu. Android hosta wraca na miejsce; nic nie jest flashowane, a gość zachowuje dane.", "完成后使用“返回主机”。主机 Android 会恢复原状；不会刷写任何内容，访客会保留其数据。", "완료되면 호스트로 돌아가기를 사용하세요. 호스트 Android가 제자리로 돌아오며 아무것도 플래시되지 않고 게스트는 데이터를 유지합니다.");
        k(ar, it, pl, zh, ko, "Choose which guest apps may use su",
                "اختر تطبيقات الضيف التي يجوز لها استخدام su", "Scegli quali app ospite possono usare su", "Wybierz, które aplikacje gościa mogą używać su", "选择哪些访客应用可以使用 su", "어떤 게스트 앱이 su를 사용할 수 있는지 선택");
        k(ar, it, pl, zh, ko, " · choose Material 3 or MiuiX",
                " · اختر Material 3 أو MiuiX", " · scegli Material 3 o MiuiX", " · wybierz Material 3 lub MiuiX", " · 选择 Material 3 或 MiuiX", " · Material 3 또는 MiuiX 선택");
        k(ar, it, pl, zh, ko, " · Material 3 uses wallpaper colours, MiuiX the HyperOS blue accent",
                " · يستخدم Material 3 ألوان الخلفية، ويستخدم MiuiX لون HyperOS الأزرق", " · Material 3 usa i colori dello sfondo, MiuiX l'accento blu di HyperOS", " · Material 3 używa kolorów tapety, MiuiX niebieskiego akcentu HyperOS", " · Material 3 使用壁纸颜色，MiuiX 使用 HyperOS 蓝色强调色", " · Material 3는 배경화면 색상, MiuiX는 HyperOS 파란색 강조색 사용");
        k(ar, it, pl, zh, ko, "Root daemon log",
                "سجل خادم الروت", "Log daemon root", "Dziennik demona root", "Root 守护进程日志", "Root 데몬 로그");
        k(ar, it, pl, zh, ko, "GsiBoot's root daemon runs inside the guest. Grant root only to apps you trust.",
                "يعمل خادم الروت الخاص بـ GsiBoot داخل الضيف. امنح الروت فقط للتطبيقات التي تثق بها.", "Il daemon root di GsiBoot gira nell'ospite. Concedi root solo alle app di cui ti fidi.", "Demon root GsiBoot działa w gościu. Przyznawaj root tylko zaufanym aplikacjom.", "GsiBoot 的 Root 守护进程运行在访客中。仅向你信任的应用授予 Root。", "GsiBoot의 Root 데몬은 게스트 안에서 실행됩니다. 신뢰하는 앱에만 Root를 부여하세요.");
        k(ar, it, pl, zh, ko, "Checking the root daemon…",
                "جارٍ فحص خادم الروت…", "Verifica del daemon root…", "Sprawdzanie demona root…", "正在检查 Root 守护进程…", "Root 데몬 확인 중…");
        k(ar, it, pl, zh, ko, "The daemon runs as root with u:r:kernel:s0. The host setting chooses whether SELinux stays permissive or switches to enforcing after the daemon is ready.",
                "يعمل الخادم بصلاحيات الروت بسياق u:r:kernel:s0. يختار إعداد المضيف ما إذا كان SELinux يبقى متساهلًا أو يتحول إلى فرض الأحكام بعد جاهزية الخادم.", "Il daemon gira come root con u:r:kernel:s0. L'impostazione host sceglie se SELinux resta permissivo o passa a enforcing dopo che il daemon è pronto.", "Demon działa jako root z u:r:kernel:s0. Ustawienie hosta decyduje, czy SELinux pozostanie permisywny, czy przejdzie w tryb wymuszania po gotowości demona.", "守护进程以 root 身份和 u:r:kernel:s0 运行。主机设置决定守护进程就绪后 SELinux 保持宽容还是切换为强制模式。", "데몬은 u:r:kernel:s0 컨텍스트로 root로 실행됩니다. 호스트 설정이 데몬 준비 후 SELinux를 허용 상태로 둘지 강제 모드로 전환할지 결정합니다.");
        k(ar, it, pl, zh, ko, "Refresh apps",
                "تحديث التطبيقات", "Aggiorna app", "Odśwież aplikacje", "刷新应用", "앱 새로 고침");
        k(ar, it, pl, zh, ko, "Most root apps are installed by the user",
                "معظم تطبيقات الروت مثبتة من المستخدم", "La maggior parte delle app root è installata dall'utente", "Większość aplikacji root jest instalowana przez użytkownika", "大多数 Root 应用由用户安装", "대부분의 Root 앱은 사용자가 설치합니다");
        k(ar, it, pl, zh, ko, "Remove root from every guest app? GsiBoot itself keeps access to the daemon.",
                "إزالة الروت من كل تطبيقات الضيف؟ يحتفظ GsiBoot نفسه بالوصول إلى الخادم.", "Rimuovere root da ogni app ospite? GsiBoot stesso mantiene l'accesso al daemon.", "Odebrać root wszystkim aplikacjom gościa? Sam GsiBoot zachowuje dostęp do demona.", "撤销所有访客应用的 Root？GsiBoot 本身仍可访问守护进程。", "모든 게스트 앱에서 Root를 제거할까요? GsiBoot 자체는 데몬에 계속 접근합니다.");
        k(ar, it, pl, zh, ko, "Appearance and information for the guest copy of GsiBoot.",
                "المظهر ومعلومات نسخة الضيف من GsiBoot.", "Aspetto e informazioni per la copia ospite di GsiBoot.", "Wygląd i informacje dla kopii GsiBoot w gościu.", "访客版 GsiBoot 的外观和信息。", "게스트용 GsiBoot의 화면과 정보입니다.");
        k(ar, it, pl, zh, ko, "About",
                "حول", "Informazioni", "O aplikacji", "关于", "정보");
        k(ar, it, pl, zh, ko, "Root daemon is not ready",
                "خادم الروت غير جاهز", "Il daemon root non è pronto", "Demon root nie jest gotowy", "Root 守护进程未就绪", "Root 데몬이 준비되지 않음");
        k(ar, it, pl, zh, ko, "Root backend: %s",
                "الواجهة الخلفية للروت: %s", "Backend root: %s", "Backend roota: %s", "Root 后端：%s", "Root 백엔드: %s");
        k(ar, it, pl, zh, ko, "SELinux: %s",
                "SELinux: %s", "SELinux: %s", "SELinux: %s", "SELinux：%s", "SELinux: %s");
        k(ar, it, pl, zh, ko, "Daemon socket: %s",
                "مقبس الخادم: %s", "Socket daemon: %s", "Gniazdo demona: %s", "守护进程套接字：%s", "데몬 소켓: %s");
        k(ar, it, pl, zh, ko, "answering",
                "يستجيب", "risponde", "odpowiada", "响应中", "응답 중");
        k(ar, it, pl, zh, ko, "not answering",
                "لا يستجيب", "non risponde", "nie odpowiada", "无响应", "응답 없음");
        k(ar, it, pl, zh, ko, "Return requested. If the screen stays black, hold power to reboot.",
                "تم طلب العودة. إذا بقي الشاشة سوداء فاستمر بالضغط على الطاقة لإعادة التشغيل.", "Ritorno richiesto. Se lo schermo resta nero, tieni premuto Power per riavviare.", "Zażądano powrotu. Jeśli ekran pozostanie czarny, przytrzymaj Power, aby zrestartować.", "已请求返回。如果屏幕保持黑屏，请按住电源键重启。", "복귀 요청됨. 화면이 검은색으로 유지되면 전원 버튼을 길게 눌러 재부팅하세요.");
        k(ar, it, pl, zh, ko, "The root daemon has not written a log yet.",
                "لم يكتب خادم الروت سجلًا بعد.", "Il daemon root non ha ancora scritto un log.", "Demon root nie zapisał jeszcze dziennika.", "Root 守护进程尚未写入日志。", "Root 데몬이 아직 로그를 기록하지 않았습니다.");
        k(ar, it, pl, zh, ko, "Guest root daemon",
                "خادم روت الضيف", "Daemon root ospite", "Demon root gościa", "访客 Root 守护进程", "게스트 Root 데몬");
        k(ar, it, pl, zh, ko, "No apps match this filter.",
                "لا توجد تطبيقات تطابق هذا الفلتر.", "Nessuna app corrisponde a questo filtro.", "Żadna aplikacja nie pasuje do filtra.", "没有符合此筛选的应用。", "이 필터와 일치하는 앱이 없습니다.");
        k(ar, it, pl, zh, ko, "system",
                "نظام", "sistema", "systemowa", "系统", "시스템");
        k(ar, it, pl, zh, ko, "Allow root request?",
                "السماح بطلب الروت؟", "Consentire la richiesta di root?", "Zezwolić na żądanie roota?", "允许 Root 请求吗？", "Root 요청을 허용할까요?");
        k(ar, it, pl, zh, ko, "Wait for the current task",
                "انتظر المهمة الحالية", "Attendi l'attività in corso", "Poczekaj na bieżące zadanie", "请等待当前任务", "현재 작업을 기다리세요");
        k(ar, it, pl, zh, ko, "Fatal items must be fixed before the guest can start. You can still try if you know the image is fine.",
                "يجب إصلاح العناصر الحاسمة قبل بدء الضيف. يمكنك المحاولة إذا كنت تعلم أن الصورة سليمة.", "Gli elementi fatali devono essere risolti prima dell'avvio dell'ospite. Puoi comunque provare se sai che l'immagine è valida.", "Krytyczne elementy muszą zostać naprawione przed startem gościa. Nadal możesz spróbować, jeśli wiesz, że obraz jest dobry.", "访客启动前必须先解决致命问题。如果你确定镜像没问题，仍可尝试。", "게스트를 시작하기 전에 치명적인 항목을 해결해야 합니다. 이미지가 정상임을 알고 있다면 계속 시도할 수 있습니다.");
        k(ar, it, pl, zh, ko, "The guest stops the current Android UI. Holding power always reboots the phone; nothing is flashed.",
                "يوقف الضيف واجهة أندرويد الحالية. الاستمرار بضغط الطاقة يعيد تشغيل الهاتف دائمًا؛ لا يُثبَّت أي شيء.", "L'ospite ferma l'interfaccia Android attuale. Tenere premuto Power riavvia sempre il telefono; nulla viene flasharo.", "Gość zatrzymuje bieżący interfejs Androida. Przytrzymanie Power zawsze restartuje telefon; nic nie jest flashowane.", "访客会停止当前 Android 界面。按住电源键始终会重启手机；不会刷写任何内容。", "게스트는 현재 Android UI를 중지합니다. 전원 버튼을 길게 누르면 항상 휴대폰이 재부팅되며 아무것도 플래시되지 않습니다.");
        k(ar, it, pl, zh, ko, "Checks need attention",
                "الفحوصات تحتاج انتباهًا", "I controlli richiedono attenzione", "Kontrole wymagają uwagi", "检查需要处理", "확인이 필요합니다");
        k(ar, it, pl, zh, ko, "Boot anyway",
                "التشغيل رغم ذلك", "Avvia comunque", "Uruchom mimo to", "仍然启动", "그래도 부팅");
        k(ar, it, pl, zh, ko, "Welcome to GsiBoot",
                "مرحبًا بك في GsiBoot", "Benvenuto in GsiBoot", "Witaj w GsiBoot", "欢迎使用 GsiBoot", "GsiBoot에 오신 것을 환영합니다");
        k(ar, it, pl, zh, ko, "Run a GSI beside your installed Android without flashing anything. GsiBoot uses a real system image, a private userdata file, and returns to the host when you are done.",
                "شغّل GSI إلى جانب أندرويد المثبت دون تثبيت أي شيء. يستخدم GsiBoot صورة نظام حقيقية وملف بيانات مستخدم خاصًا ويعود إلى المضيف عند الانتهاء.", "Esegui una GSI accanto al tuo Android installato senza flashare nulla. GsiBoot usa un'immagine di sistema reale, un file dati utente privato e torna all'host quando hai finito.", "Uruchom GSI obok zainstalowanego Androida bez niczego flashowania. GsiBoot używa prawdziwego obrazu systemu, prywatnego pliku danych użytkownika i wraca do hosta po zakończeniu.", "无需刷写，在已安装的 Android 旁运行 GSI。GsiBoot 使用真实的系统镜像和私有的用户数据文件，完成后返回主机。", "설치된 Android 옆에서 아무것도 플래시하지 않고 GSI를 실행합니다. GsiBoot는 실제 시스템 이미지와 비공개 사용자 데이터 파일을 사용하며 완료 후 호스트로 돌아갑니다.");
        k(ar, it, pl, zh, ko, "1. Root",
                "1. الروت", "1. Root", "1. Root", "1. Root", "1. Root");
        k(ar, it, pl, zh, ko, "Choose a root method in Settings. Automatic uses the bundled LSPrivilege temporary root when your kernel is supported, then falls back to su. Magisk, KernelSU and APatch all work through su.",
                "اختر طريقة الروت في الإعدادات. يستخدم التلقائي روت LSPrivilege المؤقت المرفق عند دعم نواتك ثم يرجع إلى su. تعمل Magisk وKernelSU وAPatch جميعًا عبر su.", "Scegli un metodo root in Impostazioni. Automatico usa il root temporaneo LSPrivilege incluso quando il kernel è supportato, poi ripiega su su. Magisk, KernelSU e APatch funzionano tutti tramite su.", "Wybierz metodę roota w Ustawieniach. Automatyczny używa dołączonego tymczasowego roota LSPrivilege, gdy jądro jest obsługiwane, a potem wraca do su. Magisk, KernelSU i APatch działają przez su.", "在设置中选择 Root 方式。当内核受支持时，自动模式使用内置 LSPrivilege 临时 Root，然后回退到 su。Magisk、KernelSU 和 APatch 都通过 su 工作。", "설정에서 Root 방식을 선택하세요. 자동은 커널이 지원되면 내장 LSPrivilege 임시 Root를 사용하고 이후 su로 폴백합니다. Magisk, KernelSU, APatch 모두 su를 통해 작동합니다.");
        k(ar, it, pl, zh, ko, "2. BusyBox",
                "2. BusyBox", "2. BusyBox", "2. BusyBox", "2. BusyBox", "2. BusyBox");
        k(ar, it, pl, zh, ko, "Download the static BusyBox in Settings. It supplies losetup, nsenter, mke2fs and other applets the guest scripts need when no root manager provides one.",
                "نزّل BusyBox الثابتة في الإعدادات. توفر losetup وnsenter وmke2fs وغيرها من الأدوات التي تحتاجها سكربتات الضيف عندما لا يوفر مدير الروت واحدة.", "Scarica la BusyBox statica in Impostazioni. Fornisce losetup, nsenter, mke2fs e altri applet necessari agli script dell'ospite quando nessun gestore root ne fornisce uno.", "Pobierz statyczny BusyBox w Ustawieniach. Zapewnia losetup, nsenter, mke2fs i inne aplety potrzebne skryptom gościa, gdy menedżer roota go nie dostarcza.", "在设置中下载静态 BusyBox。它在没有 Root 管理器提供时，为访客脚本提供 losetup、nsenter、mke2fs 等工具。", "설정에서 정적 BusyBox를 다운로드하세요. Root 관리자가 제공하지 않을 때 게스트 스크립트에 필요한 losetup, nsenter, mke2fs 등의 애플릿을 제공합니다.");
        k(ar, it, pl, zh, ko, "3. System image",
                "3. صورة النظام", "3. Immagine di sistema", "3. Obraz systemu", "3. 系统镜像", "3. 시스템 이미지");
        k(ar, it, pl, zh, ko, "Pick a GSI in the Catalog or upload an .img, .xz, .gz, .zip, .tar or .7z file in Library. GsiBoot extracts the image and expands sparse images automatically.",
                "اختر GSI من الكتالوج أو ارفع ملف .img أو .xz أو .gz أو .zip أو .tar أو .7z في المكتبة. يستخرج GsiBoot الصورة ويفك ضغط الصور المتفرقة تلقائيًا.", "Scegli una GSI nel Catalogo o carica un file .img, .xz, .gz, .zip, .tar o .7z in Libreria. GsiBoot estrae l'immagine ed espande automaticamente le immagini sparse.", "Wybierz GSI w Katalogu lub prześlij plik .img, .xz, .gz, .zip, .tar lub .7z w Bibliotece. GsiBoot wyodrębnia obraz i automatycznie rozwija obrazy rzadkie.", "在目录中选择 GSI，或在资料库上传 .img、.xz、.gz、.zip、.tar 或 .7z 文件。GsiBoot 会自动提取镜像并展开稀疏镜像。", "카탈로그에서 GSI를 선택하거나 라이브러리에서 .img, .xz, .gz, .zip, .tar 또는 .7z 파일을 업로드하세요. GsiBoot가 이미지를 추출하고 스파스 이미지를 자동으로 확장합니다.");
        k(ar, it, pl, zh, ko, "4. Userdata",
                "4. بيانات المستخدم", "4. Dati utente", "4. Dane użytkownika", "4. 用户数据", "4. 사용자 데이터");
        k(ar, it, pl, zh, ko, "Create a private userdata partition in Library. The guest keeps its apps and accounts there; your phone's real data is never touched.",
                "أنشئ قسم بيانات مستخدم خاصًا في المكتبة. يحتفظ الضيف بتطبيقاته وحساباته هناك؛ لا تُمس بيانات هاتفك الحقيقية أبدًا.", "Crea una partizione dati utente privata in Libreria. L'ospite conserva lì app e account; i dati reali del telefono non vengono mai toccati.", "Utwórz prywatną partycję danych użytkownika w Bibliotece. Gość trzyma tam aplikacje i konta; prawdziwe dane telefonu nigdy nie są dotykane.", "在资料库创建私有的用户数据分区。访客在其中保存应用和账户；手机的真实数据绝不会被改动。", "라이브러리에서 비공개 사용자 데이터 파티션을 만드세요. 게스트는 그곳에 앱과 계정을 보관하며 휴대폰의 실제 데이터는 절대 건드리지 않습니다.");
        k(ar, it, pl, zh, ko, "5. Boot",
                "5. التشغيل", "5. Avvio", "5. Rozruch", "5. 启动", "5. 부팅");
        k(ar, it, pl, zh, ko, "Open Boot and tap Boot guest. A pre-boot checklist verifies root, the image, userdata, BusyBox, storage and battery first. Nothing is flashed, and a reboot always restores the host.",
                "افتح التشغيل واضغط تشغيل الضيف. يتحقق قائمة فحص ما قبل التشغيل من الروت والصورة وبيانات المستخدم وBusyBox والتخزين والبطارية أولًا. لا يُثبَّت أي شيء، وإعادة التشغيل تعيد المضيف دائمًا.", "Apri Avvio e tocca Avvia ospite. Una checklist pre-avvio verifica prima root, immagine, dati utente, BusyBox, archiviazione e batteria. Nulla viene flasharo e un riavvio ripristina sempre l'host.", "Otwórz Uruchamianie i dotknij Uruchom gościa. Lista kontrolna przed startem sprawdza najpierw roota, obraz, dane użytkownika, BusyBox, pamięć i baterię. Nic nie jest flashowane, a restart zawsze przywraca hosta.", "打开启动并点击启动访客。启动前检查清单会先验证 Root、镜像、用户数据、BusyBox、存储和电池。不会刷写任何内容，重启始终会恢复主机。", "부팅을 열고 게스트 부팅을 누르세요. 부팅 전 점검 목록이 Root, 이미지, 사용자 데이터, BusyBox, 저장공간, 배터리를 먼저 확인합니다. 아무것도 플래시되지 않으며 재부팅하면 항상 호스트가 복원됩니다.");
        k(ar, it, pl, zh, ko, "Finish",
                "إنهاء", "Fine", "Zakończ", "完成", "완료");
        k(ar, it, pl, zh, ko, "Next",
                "التالي", "Avanti", "Dalej", "下一步", "다음");
        k(ar, it, pl, zh, ko, "Skip",
                "تخطي", "Salta", "Pomiń", "跳过", "건너뛰기");
        k(ar, it, pl, zh, ko, "Setup %d of %d",
                "الإعداد %d من %d", "Configurazione %d di %d", "Konfiguracja %d z %d", "设置 %d / %d", "설정 %d / %d");
        k(ar, it, pl, zh, ko, "Name for this system image",
                "اسم صورة النظام هذه", "Nome per questa immagine di sistema", "Nazwa tego obrazu systemu", "此系统镜像的名称", "이 시스템 이미지의 이름");
        k(ar, it, pl, zh, ko, "Path inside the guest this file replaces",
                "المسار داخل الضيف الذي يستبدله هذا الملف", "Percorso nell'ospite che questo file sostituisce", "Ścieżka w gościu, którą zastępuje ten plik", "此文件替换的访客内路径", "이 파일이 대체할 게스트 내부 경로");
        k(ar, it, pl, zh, ko, "Patch profiles exported",
                "تم تصدير ملفات التصحيحات", "Profili di patch esportati", "Wyeksportowano profile poprawek", "补丁配置已导出", "패치 프로필 내보내짐");
        k(ar, it, pl, zh, ko, "Export failed: %s",
                "فشل التصدير: %s", "Esportazione non riuscita: %s", "Eksport nie powiódł się: %s", "导出失败：%s", "내보내기 실패: %s");
        k(ar, it, pl, zh, ko, "Import failed: %s",
                "فشل الاستيراد: %s", "Importazione non riuscita: %s", "Import nie powiódł się: %s", "导入失败：%s", "가져오기 실패: %s");
        k(ar, it, pl, zh, ko, "Added source %s",
                "تمت إضافة المصدر %s", "Sorgente %s aggiunta", "Dodano źródło %s", "已添加来源 %s", "소스 %s 추가됨");
        k(ar, it, pl, zh, ko, "Source import failed: %s",
                "فشل استيراد المصدر: %s", "Importazione sorgente non riuscita: %s", "Import źródła nie powiódł się: %s", "来源导入失败：%s", "소스 가져오기 실패: %s");
        k(ar, it, pl, zh, ko, "Diagnostics exported",
                "تم تصدير التشخيص", "Diagnostica esportata", "Wyeksportowano diagnostykę", "诊断信息已导出", "진단 정보 내보내짐");
        k(ar, it, pl, zh, ko, "Backup imported",
                "تم استيراد النسخة الاحتياطية", "Backup importato", "Zaimportowano kopię", "备份已导入", "백업 가져옴");
        k(ar, it, pl, zh, ko, "Slot exported",
                "تم تصدير الفتحة", "Slot esportato", "Wyeksportowano slot", "槽位已导出", "슬롯 내보내짐");
        k(ar, it, pl, zh, ko, "Name for the imported slot",
                "اسم الفتحة المستوردة", "Nome per lo slot importato", "Nazwa importowanego slotu", "导入槽位的名称", "가져온 슬롯 이름");
        k(ar, it, pl, zh, ko, "No root shell available.",
                "لا تتوفر قشرة روت.", "Nessuna shell root disponibile.", "Brak powłoki root.", "没有可用的 Root Shell。", "사용 가능한 Root 셸이 없습니다.");
        k(ar, it, pl, zh, ko, "No root shell. Tap Get temporary root, or grant superuser to GsiBoot in your root manager, then retry.",
                "لا توجد قشرة روت. اضغط الحصول على روت مؤقت، أو امنح superuser لـ GsiBoot في مدير الروت، ثم أعد المحاولة.", "Nessuna shell root. Tocca Ottieni root temporaneo o concedi superuser a GsiBoot nel gestore root, poi riprova.", "Brak powłoki root. Dotknij Uzyskaj tymczasowy root lub przyznaj superuser GsiBoot w menedżerze roota, a potem spróbuj ponownie.", "没有 Root Shell。请点击获取临时 Root，或在 Root 管理器中向 GsiBoot 授予超级用户权限后重试。", "Root 셸이 없습니다. 임시 Root 받기를 누르거나 Root 관리자에서 GsiBoot에 슈퍼유저를 부여한 뒤 다시 시도하세요.");
        k(ar, it, pl, zh, ko, "Could not start the download service: %s",
                "تعذر بدء خدمة التنزيل: %s", "Impossibile avviare il servizio download: %s", "Nie udało się uruchomić usługi pobierania: %s", "无法启动下载服务：%s", "다운로드 서비스를 시작할 수 없음: %s");
        k(ar, it, pl, zh, ko, "Download failed: %s",
                "فشل التنزيل: %s", "Download non riuscito: %s", "Pobieranie nie powiodło się: %s", "下载失败：%s", "다운로드 실패: %s");
        k(ar, it, pl, zh, ko, "Paused: %s",
                "متوقف مؤقتًا: %s", "In pausa: %s", "Wstrzymano: %s", "已暂停：%s", "일시정지됨: %s");
        k(ar, it, pl, zh, ko, "%s queued",
                "%s في الانتظار", "%s in coda", "%s w kolejce", "已排队：%s", "%s 대기 중");
        k(ar, it, pl, zh, ko, "%s downloaded",
                "تم تنزيل %s", "%s scaricato", "Pobrano %s", "%s 已下载", "%s 다운로드됨");
        k(ar, it, pl, zh, ko, "Preparing…",
                "جارٍ التحضير…", "Preparazione…", "Przygotowanie…", "准备中…", "준비 중…");
        k(ar, it, pl, zh, ko, "GSI downloads",
                "تنزيلات GSI", "Download GSI", "Pobierania GSI", "GSI 下载", "GSI 다운로드");
        k(ar, it, pl, zh, ko, "Progress for catalog GSI downloads",
                "تقدم تنزيلات كتالوج GSI", "Avanzamento dei download GSI dal catalogo", "Postęp pobierań GSI z katalogu", "目录 GSI 下载进度", "카탈로그 GSI 다운로드 진행률");
        k(ar, it, pl, zh, ko, "Queue paused",
                "تم إيقاف قائمة الانتظار مؤقتًا", "Coda in pausa", "Kolejka wstrzymana", "队列已暂停", "대기열 일시정지됨");
        k(ar, it, pl, zh, ko, "Resuming queue",
                "جارٍ استئناف قائمة الانتظار", "Ripresa coda", "Wznawianie kolejki", "正在恢复队列", "대기열 재개 중");
        k(ar, it, pl, zh, ko, "Queue cleared",
                "تم مسح قائمة الانتظار", "Coda svuotata", "Kolejka wyczyszczona", "队列已清空", "대기열 지워짐");
        k(ar, it, pl, zh, ko, "Pausing…",
                "جارٍ الإيقاف المؤقت…", "Pausa…", "Wstrzymywanie…", "正在暂停…", "일시정지 중…");
        k(ar, it, pl, zh, ko, "Free in the image store: %s",
                "المساحة الحرة في مخزن الصور: %s", "Spazio libero nell'archivio immagini: %s", "Wolne miejsce w magazynie obrazów: %s", "镜像存储可用空间：%s", "이미지 저장소 여유 공간: %s");
        k(ar, it, pl, zh, ko, "Stored: %d MB · unfinished: %d",
                "المخزَّن: %d MB · غير المكتمل: %d", "Archiviati: %d MB · incompleti: %d", "Zapisano: %d MB · niedokończone: %d", "已存储：%d MB · 未完成：%d", "저장됨: %d MB · 미완료: %d");
        k(ar, it, pl, zh, ko, "%d image",
                "%d صورة", "%d immagine", "%d obraz", "%d 个镜像", "%d개 이미지");
        k(ar, it, pl, zh, ko, "%d images",
                "%d صور", "%d immagini", "%d obrazów", "%d 个镜像", "%d개 이미지");
        k(ar, it, pl, zh, ko, "%d userdata",
                "%d بيانات مستخدم", "%d dati utente", "%d dane użytkownika", "%d 个用户数据", "%d개 사용자 데이터");
        k(ar, it, pl, zh, ko, "%d backup",
                "%d نسخة احتياطية", "%d backup", "%d kopia", "%d 个备份", "%d개 백업");
        k(ar, it, pl, zh, ko, "%d backups",
                "%d نسخ احتياطية", "%d backup", "%d kopii", "%d 个备份", "%d개 백업");
        k(ar, it, pl, zh, ko, "%d of %d enabled",
                "%d من %d مفعّل", "%d di %d attivi", "%d z %d włączonych", "已启用 %d / %d", "%d / %d 활성화됨");
        k(ar, it, pl, zh, ko, "%d of %d fixes enabled",
                "تم تفعيل %d من %d إصلاح", "%d di %d correzioni attive", "Włączono %d z %d poprawek", "已启用 %d / %d 个修复", "%d / %d개 수정 활성화됨");
        k(ar, it, pl, zh, ko, "Checking free space…",
                "جارٍ فحص المساحة الحرة…", "Verifica spazio libero…", "Sprawdzanie wolnego miejsca…", "正在检查可用空间…", "여유 공간 확인 중…");
        k(ar, it, pl, zh, ko, "No system images yet.",
                "لا توجد صور نظام بعد.", "Nessuna immagine di sistema.", "Brak obrazów systemu.", "尚无系统镜像。", "아직 시스템 이미지가 없습니다.");
        k(ar, it, pl, zh, ko, "No userdata partitions yet.",
                "لا توجد أقسام بيانات مستخدم بعد.", "Nessuna partizione dati utente.", "Brak partycji danych użytkownika.", "尚无用户数据分区。", "아직 사용자 데이터 파티션이 없습니다.");
        k(ar, it, pl, zh, ko, "No backups yet.",
                "لا توجد نسخ احتياطية بعد.", "Nessun backup.", "Brak kopii zapasowych.", "尚无备份。", "아직 백업이 없습니다.");
        k(ar, it, pl, zh, ko, "no image",
                "لا صورة", "nessuna immagine", "brak obrazu", "无镜像", "이미지 없음");
        k(ar, it, pl, zh, ko, "snapshot saved",
                "تم حفظ اللقطة", "istantanea salvata", "zapisano migawkę", "快照已保存", "스냅샷 저장됨");
        k(ar, it, pl, zh, ko, " fix",
                " إصلاح", " correzione", " poprawka", " 个修复", "개 수정");
        k(ar, it, pl, zh, ko, " fixes",
                " إصلاحات", " correzioni", " poprawki", " 个修复", "개 수정");
        k(ar, it, pl, zh, ko, " · permissive",
                " · متساهل", " · permissivo", " · permisywny", " · 宽容", " · 허용");
        k(ar, it, pl, zh, ko, " · enforcing",
                " · مفروض", " · enforcing", " · wymuszany", " · 强制", " · 강제");
        k(ar, it, pl, zh, ko, "Installed version: %s",
                "الإصدار المثبّت: %s", "Versione installata: %s", "Zainstalowana wersja: %s", "已安装版本：%s", "설치된 버전: %s");
        k(ar, it, pl, zh, ko, "Device: %s\nAndroid: %s (SDK %d)",
                "الجهاز: %s\nأندرويد: %s (SDK %d)", "Dispositivo: %s\nAndroid: %s (SDK %d)", "Urządzenie: %s\nAndroid: %s (SDK %d)", "设备：%s\nAndroid：%s (SDK %d)", "기기: %s\nAndroid: %s (SDK %d)");
        k(ar, it, pl, zh, ko, "Update available: %s (you have %s).\n\n%s",
                "يتوفر تحديث: %s (لديك %s).\n\n%s", "Aggiornamento disponibile: %s (hai %s).\n\n%s", "Dostępna aktualizacja: %s (masz %s).\n\n%s", "有可用更新：%s（当前为 %s）。\n\n%s", "업데이트 가능: %s (현재 %s).\n\n%s");
        k(ar, it, pl, zh, ko, "GsiBoot is up to date (%s).",
                "GsiBoot محدث (%s).", "GsiBoot è aggiornato (%s).", "GsiBoot jest aktualny (%s).", "GsiBoot 已是最新版本（%s）。", "GsiBoot가 최신입니다 (%s).");
        k(ar, it, pl, zh, ko, "overlay library missing: %s",
                "مكتبة التراكبات مفقودة: %s", "libreria overlay mancante: %s", "brak biblioteki nakładek: %s", "缺少覆盖库：%s", "오버레이 라이브러리 누락: %s");
        k(ar, it, pl, zh, ko, "System images and the private storage each guest gets.",
                "صور النظام والتخزين الخاص الذي يحصل عليه كل ضيف.", "Immagini di sistema e lo spazio privato di ogni ospite.", "Obrazy systemu i prywatna pamięć każdego gościa.", "系统镜像以及每个访客获得的私有存储空间。", "시스템 이미지와 각 게스트가 사용하는 전용 저장 공간입니다.");
        k(ar, it, pl, zh, ko, "Stock (none)",
                "أصلي (بدون)", "Originale (nessuna)", "Domyślny (brak)", "原生（无）", "기본 (없음)");
        k(ar, it, pl, zh, ko, "Duplicates",
                "الملفات المكررة", "Duplicati", "Duplikaty", "重复文件", "중복 항목");
        k(ar, it, pl, zh, ko, "BusyBox",
                "BusyBox", "BusyBox", "BusyBox", "BusyBox", "BusyBox");
        k(ar, it, pl, zh, ko, "SELinux",
                "SELinux", "SELinux", "SELinux", "SELinux", "SELinux");
        k(ar, it, pl, zh, ko, "Kernel profile",
                "ملف تعريف النواة", "Profilo del kernel", "Profil jądra", "内核配置", "커널 프로필");
        k(ar, it, pl, zh, ko, "Temporary root",
                "الروت المؤقت", "Root temporaneo", "Tymczasowy root", "临时 Root", "임시 Root");
        k(ar, it, pl, zh, ko, "Battery",
                "البطارية", "Batteria", "Bateria", "电池", "배터리");
        k(ar, it, pl, zh, ko, "Enforcing",
                "مفروض", "Enforcing", "Wymuszany", "强制", "강제");
        k(ar, it, pl, zh, ko, "Permissive",
                "متساهل", "Permissivo", "Permisywny", "宽容", "허용");
        k(ar, it, pl, zh, ko, "temporary root",
                "الروت المؤقت", "root temporaneo", "tymczasowy root", "临时 Root", "임시 Root");
        k(ar, it, pl, zh, ko, "guest rootd",
                "خادم روت الضيف", "rootd ospite", "rootd gościa", "访客 rootd", "게스트 rootd");
        k(ar, it, pl, zh, ko, "LSPrivilege temporary root",
                "روت مؤقت عبر LSPrivilege", "root temporaneo LSPrivilege", "tymczasowy root LSPrivilege", "LSPrivilege 临时 Root", "LSPrivilege 임시 Root");
        k(ar, it, pl, zh, ko, "GsiBoot guest rootd",
                "خادم روت الضيف GsiBoot", "rootd ospite di GsiBoot", "rootd gościa GsiBoot", "GsiBoot 访客 rootd", "GsiBoot 게스트 rootd");
        k(ar, it, pl, zh, ko, "Automatic (temporary root, then su)",
                "تلقائي (روت مؤقت، ثم su)", "Automatico (root temporaneo, poi su)", "Automatycznie (tymczasowy root, potem su)", "自动（临时 Root，然后 su）", "자동 (임시 Root, 다음 su)");
        k(ar, it, pl, zh, ko, "Root manager (su): Magisk, KernelSU, APatch",
                "مدير الروت (su): Magisk وKernelSU وAPatch", "Gestore root (su): Magisk, KernelSU, APatch", "Menedżer root (su): Magisk, KernelSU, APatch", "Root 管理器（su）：Magisk、KernelSU、APatch", "Root 관리자 (su): Magisk, KernelSU, APatch");
        k(ar, it, pl, zh, ko, "not available; grant su or start temporary root",
                "غير متاح؛ امنح صلاحية su أو ابدأ الروت المؤقت", "non disponibile; concedi su o avvia il root temporaneo", "niedostępny; przyznaj su lub uruchom tymczasowy root", "不可用；请授予 su 或启动临时 Root", "사용할 수 없음; su 권한을 부여하거나 임시 Root를 시작하세요");
        k(ar, it, pl, zh, ko, "choose one in Library or the Catalog",
                "اختر واحداً من المكتبة أو الكتالوج", "scegline uno in Libreria o nel Catalogo", "wybierz jeden z Biblioteki lub Katalogu", "请在资料库或目录中选择一个", "라이브러리 또는 카탈로그에서 선택하세요");
        k(ar, it, pl, zh, ko, "create a partition in Library",
                "أنشئ قسماً في المكتبة", "crea una partizione in Libreria", "utwórz partycję w Bibliotece", "请在资料库中创建分区", "라이브러리에서 파티션을 만드세요");
        k(ar, it, pl, zh, ko, "staged copy",
                "نسخة مجهّزة", "copia preparata", "kopia przygotowana", "已暂存副本", "준비된 사본");
        k(ar, it, pl, zh, ko, "provided by the root manager",
                "يوفره مدير الروت", "fornita dal gestore root", "dostarczany przez menedżer root", "由 Root 管理器提供", "Root 관리자가 제공");
        k(ar, it, pl, zh, ko, "download it in Settings",
                "نزّله من الإعدادات", "scaricala in Impostazioni", "pobierz go w Ustawieniach", "请在设置中下载", "설정에서 다운로드하세요");
        k(ar, it, pl, zh, ko, "; enable permissive while the guest runs",
                "؛ فعّل الوضع المتساهل أثناء تشغيل الضيف", "; abilita permissivo mentre l'ospite è in esecuzione", "; włącz tryb permisywny podczas działania gościa", "；请在运行访客时启用宽容模式", "; 게스트 실행 중에는 허용 모드를 활성화하세요");
        k(ar, it, pl, zh, ko, "no bundled profile for %s",
                "لا يوجد ملف تعريف مضمّن لـ %s", "nessun profilo incluso per %s", "brak dołączonego profilu dla %s", "没有适用于 %s 的内置配置", "%s에 대한 내장 프로필이 없습니다");
        k(ar, it, pl, zh, ko, "socket is answering",
                "المقبس يستجيب", "il socket risponde", "gniazdo odpowiada", "套接字有响应", "소켓 응답 중");
        k(ar, it, pl, zh, ko, "socket is down; run Get temporary root again",
                "المقبس متوقف؛ شغّل الحصول على روت مؤقت مرة أخرى", "il socket non risponde; esegui di nuovo Ottieni root temporaneo", "gniazdo nie działa; uruchom ponownie Uzyskaj tymczasowy root", "套接字未响应；请重新获取临时 Root", "소켓이 응답하지 않습니다; 임시 Root 받기를 다시 실행하세요");
        k(ar, it, pl, zh, ko, "%s free for the guest",
                "متاح %s للضيف", "%s liberi per l'ospite", "%s wolnego dla gościa", "访客可用 %s", "게스트용 여유 공간 %s");
        k(ar, it, pl, zh, ko, "Download cancelled",
                "تم إلغاء التنزيل", "Download annullato", "Pobieranie anulowane", "下载已取消", "다운로드 취소됨");
        k(ar, it, pl, zh, ko, "GSI download",
                "تنزيل GSI", "Download GSI", "Pobieranie GSI", "GSI 下载", "GSI 다운로드");
        k(ar, it, pl, zh, ko, "APK",
                "APK", "APK", "APK", "APK", "APK");
        k(ar, it, pl, zh, ko, "APKs",
                "ملفات APK", "APK", "APK", "APK", "APK");
        k(ar, it, pl, zh, ko, "Staged: %d",
                "مجهّز: %d", "Preparate: %d", "Przygotowano: %d", "已暂存：%d", "준비됨: %d");
        k(ar, it, pl, zh, ko, "Last boot",
                "آخر تشغيل", "Ultimo avvio", "Ostatni rozruch", "上次启动", "마지막 부팅");
        k(ar, it, pl, zh, ko, "Root daemon socket: /data/local/tmp/gsiboot-rootd.sock\nAllowlist: /data/local/tmp/gsiboot-rootd.allow\nRequests: /data/local/tmp/gsiboot-rootd.requests\nAudit: /data/local/tmp/gsiboot-rootd.audit\nDenials: /data/local/tmp/gsiboot-rootd.denials",
                "مقبس خادم الروت: /data/local/tmp/gsiboot-rootd.sock\nالقائمة المسموحة: /data/local/tmp/gsiboot-rootd.allow\nالطلبات: /data/local/tmp/gsiboot-rootd.requests\nالسجل: /data/local/tmp/gsiboot-rootd.audit\nالرفض: /data/local/tmp/gsiboot-rootd.denials", "Socket del daemon root: /data/local/tmp/gsiboot-rootd.sock\nAllowlist: /data/local/tmp/gsiboot-rootd.allow\nRichieste: /data/local/tmp/gsiboot-rootd.requests\nAudit: /data/local/tmp/gsiboot-rootd.audit\nRifiuti: /data/local/tmp/gsiboot-rootd.denials", "Gniazdo demona root: /data/local/tmp/gsiboot-rootd.sock\nLista dozwolonych: /data/local/tmp/gsiboot-rootd.allow\nŻądania: /data/local/tmp/gsiboot-rootd.requests\nAudyt: /data/local/tmp/gsiboot-rootd.audit\nOdmowy: /data/local/tmp/gsiboot-rootd.denials", "Root 守护进程套接字：/data/local/tmp/gsiboot-rootd.sock\n允许列表：/data/local/tmp/gsiboot-rootd.allow\n请求：/data/local/tmp/gsiboot-rootd.requests\n审计：/data/local/tmp/gsiboot-rootd.audit\n拒绝记录：/data/local/tmp/gsiboot-rootd.denials", "루트 데몬 소켓: /data/local/tmp/gsiboot-rootd.sock\n허용 목록: /data/local/tmp/gsiboot-rootd.allow\n요청: /data/local/tmp/gsiboot-rootd.requests\n감사: /data/local/tmp/gsiboot-rootd.audit\n거부: /data/local/tmp/gsiboot-rootd.denials");
        k(ar, it, pl, zh, ko, " · sparse",
                " · متفرق", " · sparso", " · rozproszony", " · 稀疏", " · 스파스");
        k(ar, it, pl, zh, ko, "temporary root was not obtained",
                "لم يتم الحصول على الروت المؤقت", "root temporaneo non ottenuto", "nie uzyskano tymczasowego roota", "未能获取临时 Root", "임시 Root를 얻지 못했습니다");
        k(ar, it, pl, zh, ko, "slot name is empty",
                "اسم الفتحة فارغ", "il nome dello slot è vuoto", "nazwa slotu jest pusta", "槽位名称为空", "슬롯 이름이 비어 있습니다");
        k(ar, it, pl, zh, ko, "return to the host first",
                "عد إلى المضيف أولاً", "torna prima all'host", "najpierw wróć do hosta", "请先返回主机", "먼저 호스트로 돌아가세요");
        k(ar, it, pl, zh, ko, "select a system image first",
                "اختر صورة نظام أولاً", "seleziona prima un'immagine di sistema", "najpierw wybierz obraz systemu", "请先选择系统镜像", "먼저 시스템 이미지를 선택하세요");
        k(ar, it, pl, zh, ko, "could not create slot userdata",
                "تعذّر إنشاء بيانات مستخدم الفتحة", "impossibile creare i dati utente dello slot", "nie można utworzyć danych użytkownika slotu", "无法创建槽位用户数据", "슬롯 사용자 데이터를 만들지 못했습니다");
        k(ar, it, pl, zh, ko, "no slot selected",
                "لم يتم اختيار فتحة", "nessuno slot selezionato", "nie wybrano slotu", "未选择槽位", "선택된 슬롯이 없습니다");
        k(ar, it, pl, zh, ko, "snapshot failed",
                "فشل حفظ اللقطة", "salvataggio istantanea non riuscito", "zapis migawki nie powiódł się", "快照失败", "스냅샷 저장 실패");
        k(ar, it, pl, zh, ko, "this slot has no snapshot",
                "هذه الفتحة ليس لها لقطة", "questo slot non ha un'istantanea", "ten slot nie ma migawki", "此槽位没有快照", "이 슬롯에는 스냅샷이 없습니다");
        k(ar, it, pl, zh, ko, "rollback failed; snapshot kept",
                "فشل الاسترجاع؛ تم الاحتفاظ باللقطة", "ripristino non riuscito; istantanea mantenuta", "przywracanie nie powiodło się; migawka zachowana", "回滚失败；快照已保留", "롤백 실패; 스냅샷은 유지됨");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot snapshot slot",
                "BusyBox غير متاح؛ لا يمكن حفظ لقطة للفتحة", "BusyBox non disponibile; impossibile salvare l'istantanea dello slot", "BusyBox niedostępny; nie można zapisać migawki slotu", "BusyBox 不可用；无法保存槽位快照", "BusyBox를 사용할 수 없음; 슬롯 스냅샷을 저장할 수 없습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot roll back slot",
                "BusyBox غير متاح؛ لا يمكن استرجاع الفتحة", "BusyBox non disponibile; impossibile ripristinare lo slot", "BusyBox niedostępny; nie można przywrócić slotu", "BusyBox 不可用；无法回滚槽位", "BusyBox를 사용할 수 없음; 슬롯을 롤백할 수 없습니다");
        k(ar, it, pl, zh, ko, "root is required to stage host apps",
                "الروت مطلوب لتجهيز تطبيقات المضيف", "serve root per preparare le app dell'host", "do przygotowania aplikacji hosta wymagany jest root", "暂存主机应用需要 Root", "호스트 앱을 준비하려면 Root가 필요합니다");
        k(ar, it, pl, zh, ko, "cleared staged host apps",
                "تم مسح تطبيقات المضيف المجهّزة", "app host preparate rimosse", "wyczyszczono przygotowane aplikacje hosta", "已清除暂存的主机应用", "준비된 호스트 앱을 지웠습니다");
        k(ar, it, pl, zh, ko, "temporary files cleared",
                "تم مسح الملفات المؤقتة", "file temporanei rimossi", "wyczyszczono pliki tymczasowe", "临时文件已清除", "임시 파일을 정리했습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot create a backup",
                "BusyBox غير متاح؛ لا يمكن إنشاء نسخة احتياطية", "BusyBox non disponibile; impossibile creare un backup", "BusyBox niedostępny; nie można utworzyć kopii zapasowej", "BusyBox 不可用；无法创建备份", "BusyBox를 사용할 수 없음; 백업을 만들 수 없습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot restore a backup",
                "BusyBox غير متاح؛ لا يمكن استعادة نسخة احتياطية", "BusyBox non disponibile; impossibile ripristinare un backup", "BusyBox niedostępny; nie można przywrócić kopii zapasowej", "BusyBox 不可用；无法恢复备份", "BusyBox를 사용할 수 없음; 백업을 복원할 수 없습니다");
        k(ar, it, pl, zh, ko, "backup failed",
                "فشل النسخ الاحتياطي", "backup non riuscito", "tworzenie kopii nie powiodło się", "备份失败", "백업 실패");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot verify backup",
                "BusyBox غير متاح؛ لا يمكن التحقق من النسخة الاحتياطية", "BusyBox non disponibile; impossibile verificare il backup", "BusyBox niedostępny; nie można sprawdzić kopii zapasowej", "BusyBox 不可用；无法验证备份", "BusyBox를 사용할 수 없음; 백업을 확인할 수 없습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot resize userdata",
                "BusyBox غير متاح؛ لا يمكن تغيير حجم بيانات المستخدم", "BusyBox non disponibile; impossibile ridimensionare i dati utente", "BusyBox niedostępny; nie można zmienić rozmiaru danych użytkownika", "BusyBox 不可用；无法调整用户数据大小", "BusyBox를 사용할 수 없음; 사용자 데이터 크기를 조절할 수 없습니다");
        k(ar, it, pl, zh, ko, "resize2fs is not available on this ROM",
                "resize2fs غير متاح في هذا النظام", "resize2fs non è disponibile in questa ROM", "resize2fs nie jest dostępny w tym ROM-ie", "此 ROM 中没有 resize2fs", "이 ROM에는 resize2fs가 없습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot hash files",
                "BusyBox غير متاح؛ لا يمكن حساب تجزئات الملفات", "BusyBox non disponibile; impossibile calcolare gli hash", "BusyBox niedostępny; nie można obliczyć skrótów plików", "BusyBox 不可用；无法计算文件哈希", "BusyBox를 사용할 수 없음; 파일 해시를 계산할 수 없습니다");
        k(ar, it, pl, zh, ko, "no duplicate files found by SHA-256",
                "لم يتم العثور على ملفات مكررة باستخدام SHA-256", "nessun file duplicato trovato con SHA-256", "nie znaleziono duplikatów według SHA-256", "未发现 SHA-256 相同的重复文件", "SHA-256로 중복 파일을 찾지 못했습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot detach loop devices",
                "BusyBox غير متاح؛ لا يمكن فصل أجهزة loop", "BusyBox non disponibile; impossibile scollegare i dispositivi loop", "BusyBox niedostępny; nie można odłączyć urządzeń loop", "BusyBox 不可用；无法分离 loop 设备", "BusyBox를 사용할 수 없음; loop 장치를 분리할 수 없습니다");
        k(ar, it, pl, zh, ko, "BusyBox unavailable; cannot create userdata",
                "BusyBox غير متاح؛ لا يمكن إنشاء بيانات المستخدم", "BusyBox non disponibile; impossibile creare i dati utente", "BusyBox niedostępny; nie można utworzyć danych użytkownika", "BusyBox 不可用；无法创建用户数据", "BusyBox를 사용할 수 없음; 사용자 데이터를 만들 수 없습니다");
        k(ar, it, pl, zh, ko, "aborting: less than half the requested size is free",
                "إلغاء: المساحة الحرة أقل من نصف الحجم المطلوب", "interruzione: meno della metà della dimensione richiesta è libera", "przerywanie: wolne jest mniej niż połowa żądanego rozmiaru", "已中止：可用空间不足请求大小的一半", "중단: 요청한 크기의 절반 미만의 여유 공간만 있습니다");
        k(ar, it, pl, zh, ko, "failed to create image",
                "فشل إنشاء الصورة", "creazione dell'immagine non riuscita", "nie udało się utworzyć obrazu", "创建镜像失败", "이미지를 만들지 못했습니다");
        k(ar, it, pl, zh, ko, "no root",
                "لا يوجد روت", "nessun root", "brak roota", "没有 Root", "Root 없음");
        k(ar, it, pl, zh, ko, "BusyBox missing; open Settings and download it, then retry.",
                "BusyBox مفقود؛ افتح الإعدادات ونزّله ثم أعد المحاولة.", "BusyBox mancante; apri Impostazioni, scaricalo e riprova.", "Brak BusyBox; otwórz Ustawienia, pobierz go i spróbuj ponownie.", "缺少 BusyBox；请打开设置下载后重试。", "BusyBox가 없습니다; 설정에서 다운로드한 후 다시 시도하세요.");
        k(ar, it, pl, zh, ko, "launching; the screen will go black and the guest takes over",
                "جارٍ التشغيل؛ ستصبح الشاشة سوداء ويتولى الضيف التحكم", "avvio; lo schermo diventerà nero e l'ospite prenderà il controllo", "uruchamianie; ekran zgaśnie i gość przejmie kontrolę", "正在启动；屏幕将变黑并由访客接管", "시작 중; 화면이 꺼지고 게스트가 제어합니다");
        k(ar, it, pl, zh, ko, "setup done",
                "اكتمل الإعداد", "configurazione completata", "konfiguracja zakończona", "设置完成", "설정 완료");
        k(ar, it, pl, zh, ko, "BusyBox unavailable",
                "BusyBox غير متاح", "BusyBox non disponibile", "BusyBox niedostępny", "BusyBox 不可用", "BusyBox를 사용할 수 없음");
        k(ar, it, pl, zh, ko, "metadata updated",
                "تم تحديث البيانات الوصفية", "metadati aggiornati", "zaktualizowano metadane", "元数据已更新", "메타데이터 업데이트됨");
        k(ar, it, pl, zh, ko, "overlays cleared",
                "تم مسح التراكبات", "overlay rimossi", "wyczyszczono nakładki", "覆盖层已清除", "오버레이를 지웠습니다");
        k(ar, it, pl, zh, ko, "a download is queued or running; finish or cancel it first",
                "يوجد تنزيل في قائمة الانتظار أو قيد التشغيل؛ أنهه أو ألغه أولاً", "un download è in coda o in corso; termina o annullalo prima", "pobieranie jest w kolejce lub trwa; dokończ je lub anuluj najpierw", "有下载正在排队或进行中；请先完成或取消它", "대기 중이거나 진행 중인 다운로드가 있습니다; 먼저 완료하거나 취소하세요");
        k(ar, it, pl, zh, ko, "the guest is running: use RETURN TO HOST first",
                "الضيف قيد التشغيل: استخدم العودة إلى المضيف أولاً", "l'ospite è in esecuzione: usa prima Torna all'host", "gość działa: najpierw użyj Wróć do hosta", "访客正在运行：请先使用返回主机", "게스트가 실행 중입니다: 먼저 호스트로 돌아가기를 사용하세요");
        k(ar, it, pl, zh, ko, "the guest is running or still mounted: use RETURN TO HOST first",
                "الضيف قيد التشغيل أو لا يزال مثبتاً: استخدم العودة إلى المضيف أولاً", "l'ospite è in esecuzione o ancora montato: usa prima Torna all'host", "gość działa lub jest nadal zamontowany: najpierw użyj Wróć do hosta", "访客正在运行或仍已挂载：请先使用返回主机", "게스트가 실행 중이거나 아직 마운트되어 있습니다: 먼저 호스트로 돌아가기를 사용하세요");
        k(ar, it, pl, zh, ko, "the temporary-root socket stopped answering; using su",
                "توقف مقبس الروت المؤقت عن الاستجابة؛ يتم استخدام su", "il socket del root temporaneo non risponde più; uso su", "gniazdo tymczasowego roota przestało odpowiadać; używam su", "临时 Root 套接字无响应；改用 su", "임시 Root 소켓이 응답하지 않아 su를 사용합니다");
        k(ar, it, pl, zh, ko, "pending root requests cleared",
                "تم مسح طلبات الروت المعلّقة", "richieste root in sospeso rimosse", "wyczyszczono oczekujące żądania roota", "待处理的 Root 请求已清除", "대기 중인 Root 요청을 지웠습니다");
        k(ar, it, pl, zh, ko, "guest root audit cleared",
                "تم مسح سجل تدقيق روت الضيف", "log di audit del root ospite rimosso", "wyczyszczono audyt roota gościa", "访客 Root 审计日志已清除", "게스트 Root 감사 로그를 지웠습니다");
        k(ar, it, pl, zh, ko, "guest root denials cleared",
                "تم مسح سجل رفض روت الضيف", "registro dei rifiuti del root ospite rimosso", "wyczyszczono rejestr odmów roota gościa", "访客 Root 拒绝记录已清除", "게스트 Root 거부 기록을 지웠습니다");
        k(ar, it, pl, zh, ko, "all guest app root grants revoked",
                "تم سحب جميع صلاحيات الروت لتطبيقات الضيف", "tutte le autorizzazioni root delle app ospite revocate", "cofnięto wszystkie uprawnienia roota aplikacji gościa", "已撤销所有访客应用的 Root 权限", "모든 게스트 앱의 Root 권한을 취소했습니다");
        k(ar, it, pl, zh, ko, "asking the guest root daemon to return to the host…",
                "يُطلب من خادم روت الضيف العودة إلى المضيف…", "richiesta al daemon root ospite di tornare all'host…", "wysyłanie żądania powrotu do hosta do demona root gościa…", "正在请求访客 Root 守护进程返回主机…", "게스트 루트 데몬에 호스트 복귀를 요청하는 중…");
        k(ar, it, pl, zh, ko, "saving 7z archive temporarily…",
                "حفظ أرشيف 7z مؤقتًا…", "salvataggio temporaneo dell'archivio 7z…", "tymczasowe zapisywanie archiwum 7z…", "正在临时保存 7z 压缩包…", "7z 아카이브를 임시로 저장하는 중…");
        k(ar, it, pl, zh, ko, "sparse image, expanding",
                "صورة متفرقة، جارٍ التوسيع", "immagine sparsa, espansione", "obraz rozproszony, rozwijanie", "稀疏镜像，正在展开", "스파스 이미지 확장 중");
        k(ar, it, pl, zh, ko, "no image selected",
                "لم يتم اختيار صورة", "nessuna immagine selezionata", "nie wybrano obrazu", "未选择镜像", "선택된 이미지가 없습니다");
        k(ar, it, pl, zh, ko, "slot not found",
                "الفتحة غير موجودة", "slot non trovato", "nie znaleziono slotu", "找不到槽位", "슬롯을 찾을 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot open the destination",
                "لا يمكن فتح الوجهة", "impossibile aprire la destinazione", "nie można otworzyć miejsca docelowego", "无法打开目标位置", "대상을 열 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot open destination",
                "لا يمكن فتح الوجهة", "impossibile aprire la destinazione", "nie można otworzyć miejsca docelowego", "无法打开目标位置", "대상을 열 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot open the selected file",
                "لا يمكن فتح الملف المحدد", "impossibile aprire il file selezionato", "nie można otworzyć wybranego pliku", "无法打开所选文件", "선택한 파일을 열 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot open file",
                "لا يمكن فتح الملف", "impossibile aprire il file", "nie można otworzyć pliku", "无法打开文件", "파일을 열 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot read file",
                "لا يمكن قراءة الملف", "impossibile leggere il file", "nie można odczytać pliku", "无法读取文件", "파일을 읽을 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot read the selected backup",
                "لا يمكن قراءة النسخة الاحتياطية المحددة", "impossibile leggere il backup selezionato", "nie można odczytać wybranej kopii zapasowej", "无法读取所选备份", "선택한 백업을 읽을 수 없습니다");
        k(ar, it, pl, zh, ko, "cannot read the selected slot file",
                "لا يمكن قراءة ملف الفتحة المحدد", "impossibile leggere il file slot selezionato", "nie można odczytać wybranego pliku slotu", "无法读取所选槽位文件", "선택한 슬롯 파일을 읽을 수 없습니다");
        k(ar, it, pl, zh, ko, "userdata was not extracted",
                "لم يتم استخراج بيانات المستخدم", "i dati utente non sono stati estratti", "nie wyodrębniono danych użytkownika", "用户数据未解压", "사용자 데이터가 추출되지 않았습니다");
        k(ar, it, pl, zh, ko, "not a valid GsiBoot slot export",
                "ليست تصدير فتحة GsiBoot صالحاً", "non è un'esportazione slot GsiBoot valida", "to nie jest prawidłowy eksport slotu GsiBoot", "不是有效的 GsiBoot 槽位导出文件", "유효한 GsiBoot 슬롯 내보내기가 아닙니다");
        k(ar, it, pl, zh, ko, "no patch profiles found",
                "لم يتم العثور على ملفات تعريف للإصلاحات", "nessun profilo di patch trovato", "nie znaleziono profili poprawek", "未找到修复配置", "패치 프로필을 찾을 수 없습니다");
        k(ar, it, pl, zh, ko, "target must be an absolute path inside the guest",
                "يجب أن يكون الهدف مسارًا مطلقًا داخل الضيف", "la destinazione deve essere un percorso assoluto nel guest", "ścieżka docelowa musi być absolutna wewnątrz gościa", "目标必须是访客内的绝对路径", "대상은 게스트 내부의 절대 경로여야 합니다");
        k(ar, it, pl, zh, ko, "not an ext4 or EROFS filesystem image. GSIs ship system.img as ext4 or EROFS (possibly sparse).",
                "ليست صورة نظام ملفات ext4 أو EROFS. تأتي صور GSI بصيغة ext4 أو EROFS (وقد تكون متفرقة).", "non è un'immagine filesystem ext4 o EROFS. Le GSI includono system.img come ext4 o EROFS (eventualmente sparso).", "to nie jest obraz systemu plików ext4 ani EROFS. GSI dostarczają system.img jako ext4 lub EROFS (możliwie rozproszony).", "不是 ext4 或 EROFS 文件系统镜像。GSI 的 system.img 为 ext4 或 EROFS（可能为稀疏镜像）。", "ext4 또는 EROFS 파일 시스템 이미지가 아닙니다. GSI는 system.img를 ext4 또는 EROFS(스파스일 수 있음)로 제공합니다.");
        k(ar, it, pl, zh, ko, "the server would not resume the interrupted download",
                "رفض الخادم استئناف التنزيل المتوقف", "il server non ha ripreso il download interrotto", "serwer nie wznowił przerwanego pobierania", "服务器不允许恢复中断的下载", "서버가 중단된 다운로드를 재개하지 않았습니다");
        k(ar, it, pl, zh, ko, "root is not available",
                "الروت غير متاح", "il root non è disponibile", "root nie jest dostępny", "Root 不可用", "Root를 사용할 수 없습니다");
        k(ar, it, pl, zh, ko, "the 7z archive contains no image",
                "أرشيف 7z لا يحتوي على صورة", "l'archivio 7z non contiene immagini", "archiwum 7z nie zawiera obrazu", "7z 压缩包中没有镜像", "7z 아카이브에 이미지가 없습니다");
        k(ar, it, pl, zh, ko, "not an ext4, EROFS or sparse image",
                "ليست صورة ext4 أو EROFS أو صورة متفرقة", "non è un'immagine ext4, EROFS o sparsa", "to nie jest obraz ext4, EROFS ani rozproszony", "不是 ext4、EROFS 或稀疏镜像", "ext4, EROFS 또는 스파스 이미지가 아닙니다");
        k(ar, it, pl, zh, ko, "archive nesting is too deep",
                "تداخل الأرشيفات عميق جداً", "l'annidamento degli archivi è troppo profondo", "zagnieżdżenie archiwów jest zbyt głębokie", "压缩包嵌套层数过多", "아카이브 중첩이 너무 깊습니다");
        k(ar, it, pl, zh, ko, "not a sparse image",
                "ليست صورة متفرقة", "non è un'immagine sparsa", "to nie jest obraz rozproszony", "不是稀疏镜像", "스파스 이미지가 아닙니다");
        k(ar, it, pl, zh, ko, "no download URL for this entry",
                "لا يوجد رابط تنزيل لهذا العنصر", "nessun URL di download per questa voce", "brak adresu URL pobierania dla tego wpisu", "此条目没有下载链接", "이 항목에는 다운로드 URL이 없습니다");
        k(ar, it, pl, zh, ko, "the zip contains no .img/.raw/.bin entry",
                "ملف zip لا يحتوي على مدخل .img/.raw/.bin", "lo zip non contiene voci .img/.raw/.bin", "archiwum zip nie zawiera wpisu .img/.raw/.bin", "zip 中没有 .img/.raw/.bin 文件", "zip에 .img/.raw/.bin 항목이 없습니다");
        k(ar, it, pl, zh, ko, "the tar contains no .img/.raw/.bin entry",
                "ملف tar لا يحتوي على مدخل .img/.raw/.bin", "il tar non contiene voci .img/.raw/.bin", "archiwum tar nie zawiera wpisu .img/.raw/.bin", "tar 中没有 .img/.raw/.bin 文件", "tar에 .img/.raw/.bin 항목이 없습니다");
        k(ar, it, pl, zh, ko, "7z archive: use the Catalog page for automatic extraction, or extract it on a PC first",
                "أرشيف 7z: استخدم صفحة الكتالوج للاستخراج التلقائي، أو استخرجه على الكمبيوتر أولاً", "archivio 7z: usa la pagina Catalogo per l'estrazione automatica oppure estrailo prima su un PC", "archiwum 7z: użyj strony Katalog do automatycznego rozpakowania lub rozpakuj je najpierw na komputerze", "7z 压缩包：请使用目录页面自动解压，或先在电脑上解压", "7z 아카이브: 카탈로그 페이지에서 자동으로 추출하거나 PC에서 먼저 추출하세요");
        k(ar, it, pl, zh, ko, "truncated raw chunk",
                "جزء خام مقطوع", "blocco raw troncato", "obcięty blok raw", "原始块被截断", "잘린 raw 청크");
        k(ar, it, pl, zh, ko, "expanding Android sparse image",
                "توسيع صورة Android المتفرقة", "espansione dell'immagine sparsa Android", "rozwijanie rozproszonego obrazu Android", "正在展开 Android 稀疏镜像", "Android 스파스 이미지 확장 중");
        k(ar, it, pl, zh, ko, "no SHA-256 published for this entry; the download was not verified",
                "لم يُنشر SHA-256 لهذا العنصر؛ لم يتم التحقق من التنزيل", "nessun SHA-256 pubblicato per questa voce; il download non è stato verificato", "brak opublikowanego SHA-256 dla tego wpisu; pobieranie nie zostało zweryfikowane", "此条目未发布 SHA-256；下载未经验证", "이 항목에는 공개된 SHA-256이 없어 다운로드가 검증되지 않았습니다");
        k(ar, it, pl, zh, ko, "saved system image '%s' and selected it",
                "تم حفظ صورة النظام '%s' واختيارها", "immagine di sistema '%s' salvata e selezionata", "zapisano obraz systemu '%s' i wybrano go", "已保存并选择系统镜像 '%s'", "시스템 이미지 '%s'을(를) 저장하고 선택했습니다");
    }

    static void set(Context c) {
        SharedPreferences p = c.getSharedPreferences("gsiboot", Context.MODE_PRIVATE);
        String saved = p.getString("uiLang", SYSTEM);
        String resolved = saved == null ? SYSTEM : saved;
        if (resolved.isEmpty()) {
            String sys = Locale.getDefault().getLanguage();
            resolved = supported(sys) ? sys : EN;
            system = true;
        } else {
            system = false;
        }
        use(supported(resolved) ? resolved : EN);
    }

    /** Applies a language tag (used by {@link #set}, {@link #localized} and desktop tests). */
    static void use(String value) {
        String resolved = value == null ? SYSTEM : value;
        if (resolved.isEmpty()) {
            String sys = Locale.getDefault().getLanguage();
            tag = supported(sys) ? sys : EN;
            system = true;
        } else {
            tag = supported(resolved) ? resolved : EN;
            system = false;
        }
        locale = Locale.forLanguageTag(tag);
    }

    static String tag() { return tag; }

    static Locale locale() { return locale; }

    static boolean rtl() { return AR.equals(tag); }

    static boolean isSystem() { return system; }

    static Context localized(Context base) {
        SharedPreferences p = base.getSharedPreferences("gsiboot", Context.MODE_PRIVATE);
        String saved = p.getString("uiLang", SYSTEM);
        String resolved = saved == null ? SYSTEM : saved;
        if (resolved.isEmpty()) {
            String sys = Locale.getDefault().getLanguage();
            resolved = supported(sys) ? sys : EN;
            system = true;
        } else {
            system = false;
        }
        if (!supported(resolved)) resolved = EN;
        tag = resolved;
        locale = Locale.forLanguageTag(resolved);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        config.setLayoutDirection(locale);
        return base.createConfigurationContext(config);
    }

    private static boolean supported(String tag) {
        for (String t : TAGS) if (t.equals(tag)) return true;
        return false;
    }

    static String name(String tag) {
        for (int i = 0; i < TAGS.length; i++) if (TAGS[i].equals(tag)) return NAMES[i];
        return NAMES[0];
    }

    static String t(CharSequence text) {
        if (text == null) return "";
        String s = text.toString();
        if (EN.equals(tag) || s.isEmpty()) return s;
        Map<String, String> table = TABLES.get(tag);
        if (table == null) return s;
        String exact = table.get(s);
        if (exact != null) return exact;
        // Dynamic strings ("Root backend: ...") are translated phrase by phrase. Only keys
        // with a space or a trailing punctuation are used, so a short label cannot rewrite
        // an unrelated word inside a sentence.
        String out = s;
        for (Map.Entry<String, String> e : PHRASES.get(tag)) {
            String key = e.getKey();
            if (key.length() < 6 || (!key.contains(" ") && !key.endsWith(":") && !key.endsWith("…"))) continue;
            if (out.contains(key)) out = out.replace(key, e.getValue());
        }
        return out;
    }

    static String f(String pattern, Object... args) {
        return String.format(locale, t(pattern), args);
    }
}
