# تقرير التحقق — Roploop 4.0

**تاريخ التحقق:** 2026-12-29  
**بيئة البناء:** Windows، JDK 17.0.21.1+2، Android SDK Platform 34، Build-Tools 34.0.0، Gradle Wrapper (بناء دون اتصال `--offline`).

---

## 1) الخلاصة التنفيذية

| البند | النتيجة |
|---|---|
| بناء المشروع | ✅ `BUILD SUCCESSFUL` |
| اختبارات الوحدة | ✅ **226 اختباراً، 0 فشل، 0 أخطاء** في 23 صنفاً |
| حزمة APK | ✅ `app-debug.apk` — 1,079,823 بايت (مبنية من المصدر النظيف) |
| بصمة APK (SHA-256) | `9B9A1B63B0511A62E0431BC0B14795BDDBE94D3AF39767FC79CC2805237B8B1A` |
| التحقق من التوقيع | ✅ `Verifies` — APK Signature Scheme v2 (كافٍ لـ minSdk 24) |
| الحزمة/الإصدار | `com.roploop.app`، versionCode 5، versionName 4.0 |
| الشاشة الرئيسية | `com.roploop.app.GalleryActivity` |
| الأذونات | `WRITE/READ_EXTERNAL_STORAGE` بحد `maxSdkVersion=28` فقط |
| الاعتماديات الخارجية | ✅ صفر (فقط JUnit 4.13.2 للاختبارات) |
| تطابق النصوص | ✅ 229 مفتاحاً عربياً = 229 إنجليزياً، بلا تكرار أو فراغات |
| فحص XML لـ SVG | ✅ 237 عقدة، XML صالح |
| اختبار على جهاز/محاكٍ | ❌ غير متاح في البيئة (غير مُنفَّذ) |

---

## 2) البناء والاختبارات

الأمر المنفَّذ:

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug
```

النتيجة: `BUILD SUCCESSFUL` (تحذير وحيد غير مؤثر: `ACTION_MEDIA_SCANNER_SCAN_FILE` مهجور في `ImageSaver.kt`، مع بقاء السلوك المطلوب لأندرويد 9 وأقدم).

### توزيع الاختبارات (23 صنفاً، 226 اختباراً)

| الصنف | العدد | الصنف | العدد |
|---|---:|---|---:|
| BrushLibraryTest | 9 | ShapeSnapperTest | 17 |
| CameraRotationTest | 7 | SketchbookStoreTest | 9 |
| CameraTest | 8 | SketchExtensionsTest | 26 |
| ColorMathTest | 9 | SketchSelectionTest | 10 |
| DxfExporterTest | 6 | SketchSerializerTest | 12 |
| GalleryStoreTest | 10 | SketchTest | 20 |
| PdfExporterTest | 9 | StrokePathBuilderTest | 6 |
| PressureInkTest | 6 | StrokeSmootherTest | 7 |
| PsdWriterTest | 7 | StrokeTest | 5 |
| SerializerV3Test | 8 | SvgExporterTest | 10 |
| | | SvgExporterV3Test | 15 |
| | | SymmetryTest | 7 |
| | | Vec2Test | 3 |

---

## 3) فحص APK

### `aapt2 dump badging`
```text
package: name='com.roploop.app' versionCode='5' versionName='4.0' compileSdkVersion='34'
sdkVersion:'24'
targetSdkVersion:'34'
uses-permission: name='android.permission.WRITE_EXTERNAL_STORAGE' maxSdkVersion='28'
uses-permission: name='android.permission.READ_EXTERNAL_STORAGE' maxSdkVersion='28'
application-label:'Roploop'
launchable-activity: name='com.roploop.app.GalleryActivity'
```

### `apksigner verify --verbose --print-certs`
```text
Verifies
Verified using v2 scheme (APK Signature Scheme v2): true
Signer #1 certificate DN: C=US, O=Android, CN=Android Debug
Signer #1 certificate SHA-256 digest: 2653dcf09065cef18f79a0eb9f0418b6b79326840f069c22c1eaab1f8f449a31
```

> التوقيع تجريبي (Android Debug) لأغراض الاختبار والتثبيت الجانبي؛ النشر على Google Play يتطلب مفتاح إصدار خاصاً وبناء `release` موقّعاً.

---

## 4) أخطاء حقيقية اكتُشفت وأُصلحت أثناء التحقق

لم تكن الاختبارات السابقة كافية وحدها؛ مولّد المعاينات كشف مشكلتين فعليتين:

1. **`ShapeSnapper.autoDetect` صنّف مستطيلاً مرسوماً باليد كبيضاوي** (كان يعتمد على نسبة ملء المساحة فقط).
   - الإصلاح: فحص هندسي صريح — تغطية الزوايا الأربع + قرب النقاط من الأضلاع للمستطيل، وانحراف شعاعي مُطبَّع (متوسط ≤ 0.12 ونقاط شاذة ≤ 1/12) للبيضاوي.
   - أُضيفت 3 اختبارات: مستطيل متعرج → 5 رؤوس، بيضاوي مشوّش يبقى بيضاوياً، مستطيل بزوايا مستديرة → مستطيل. `ShapeSnapperTest` أصبح 17 اختباراً.
   - المعاينة `shapes_auto.png`: الدائرة → 49 نقطة، المستطيل → 5 نقاط، الخط → نقطتان، المثلث → `null` (يبقى حراً).
2. **`SvgExporter` كان يُخرج XML غير صالح** بعلامة اقتباس مزدوجة قبل `/>` (وقبل `opacity`) في الخطوط ذات الضغط المتغير/الثابتة/شبه الشفافة.
   - الإصلاح: إغلاق السمات بشكل صحيح في `appendStroke` دون تغيير مخرجات SVG القديمة المتوقعة في الاختبارات.
   - أُضيف اختباران يحلّلان SVG بمحلل DOM صارم (`DocumentBuilderFactory`) لكل أنواع الخطوط (ضغط متغير، ثابت، شفاف، هوائي، منقّط، تعبئة، نقطة واحدة، نص، صورة، إطار عمل، شفاف، فارغ). `SvgExporterV3Test` أصبح 15 اختباراً.
   - بعد الإصلاح: `sample.svg` يُحلَّل بنجاح (root=`svg`، 237 عقدة).
3. **حزمة APK المبنية تراكمياً في مجلد المشروع كانت تحوي 118,648 بايت بيانات قديمة غير مرجعية** (فجوة قبل أحد مدخلات ZIP)؛ حجمها 1,192,175 بايت بينما مدخلاتها الفعلية مطابقة.
   - الإصلاح: فُكّ أرشيف المصدر النظيف في مجلد مؤقت مستقل وبُني هناك من الصفر (`ANDROID_HOME` فقط، دون أي مخرجات سابقة): `BUILD SUCCESSFUL`، 223 اختباراً ناجحاً، وحجم APK الناتج 1,073,527 بايت.
   - أُعتمد هذا الـAPK النظيف في التسليم، وأُعيد فحص `aapt2` و`apksigner` عليه (النتائج في القسم 3).

---

## 5) التحقق من مخرجات التصدير (ملفات حقيقية من النواة)

المولّدة عبر `tools/Preview.java` بعد آخر بناء:

| الملف | الحجم (بايت) | فحص السلامة |
|---|---:|---|
| `sample.svg` | 34,459 | XML صالح، 237 عقدة، بلا اقتباسات مزدوجة |
| `sample_vector.pdf` | 13,961 | `%PDF-1.4`، `startxref=13694` يشير إلى `xref`، 9 كائنات، `%%EOF` واحد |
| `sample.dxf` | 37,561 | 6,333 سطراً، 309 كيانات، ينتهي بـ`EOF` |
| `sample.psd` | 768,040 | `8BPS`، الإصدار 1، 3 قنوات، 400×640، عمق 8، نمط RGB (3)، الحجم = الترويسة + 400×640×3 |

باقي المعاينات: `brushes.png` (1,435,526 بايت)، `shapes.png` (68,075)، `shapes_auto.png` (37,279)، `papers.png` (27,086)، `artwork_demo.png` (105,125)، `canvas.png` (21,128)، `wheel.png` (321,146).

أُعيد توليد جميع المعاينات والملفات الأحد عشر من **المصدر النظيف المستخرج من الأرشيف** (`tools/Preview.java` + أصناف `core` المبنية هناك)، وجاءت البصمات SHA-256 مطابقة **بتاً-بتاً** للملفات المسلَّمة في `previews/`.

> ملاحظة: صور PNG المعاينات يرسمها Java2D لأغراض مراجعة التصميم. على الجهاز يستخدم التطبيق `StrokePainter` (Android Canvas) بمحركات الفرش الـ18.

---

## 6) تدقيق الكود والموارد

| الفحص | النتيجة |
|---|---|
| ملفات Kotlin الرئيسية | 30 ملفاً (20 في `core` + 10 في التطبيق)، 7,898 سطراً، 355,998 بايت |
| ملفات الاختبار | 23 ملفاً، 3,090 سطراً، 130,600 بايت |
| استيرادات خارجية في الكود الرئيسي | صفر (فقط `android.*` و`java.*` و`javax.*` و`kotlin.*` وتحت `com.roploop.*`) |
| مراجع AndroidX/Material | صفر |
| اعتماديات `app/build.gradle.kts` | `testImplementation("junit:junit:4.13.2")` فقط |
| `values/strings.xml` | 229 مفتاحاً، 0 تكرار، 0 فراغ |
| `values-en/strings.xml` | 229 مفتاحاً، 0 تكرار، 0 فراغ، مطابق للعربية |
| مفاتيح `R.string.*` المستخدمة في الكود | كلها موجودة (0 مفقود) |
| التخطيطات | 2 (`activity_gallery.xml`، `activity_main.xml`) |
| `AndroidManifest.xml` | `GalleryActivity` هي MAIN/LAUNCHER، `MainActivity` غير مُصدَّرة، `supportsRtl=true` |

---

### إعادة البناء من أرشيف المصدر النظيف
```text
المجلد المؤقت: %LOCALAPPDATA%\Temp\opencode\deliverable-check
الأمر: gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug
النتيجة: BUILD SUCCESSFUL in 36s
الاختبارات: 223 ناجحاً، 0 فشل، 0 أخطاء (23 صنفاً)
APK الناتج: 1,073,527 بايت
SHA-256: 17DA39242C1E4CD5E0FF1D265DD38E34B751C49C3E275AFDB06845F3696D359C
```

---

## 7) ما لم يُتحقق منه (بصراحة)

- **لا اختبار تشغيل فعلي على جهاز أو محاكٍ Android** لعدم توفر جهاز/محاكٍ في بيئة الإعداد؛ لم تُختبر لمسات الواجهة، ودورات الحياة، ومنتقي الملفات (SAF)، وأذونات التخزين على أندرويد 9 وأقدم ميدانياً. ينطبق ذلك أيضاً على منتقي اللون من اللوحة (Eyedropper) واستيراد PDF عبر `PdfRenderer` وتصدير PSD متعدد الطبقات من `StrokePainter` (المختبر وحدوياً هو بنية ملف PSD نفسها).
- **لم تُختبر مخرجات PDF النقطي/PNG/JPG/PSD المولّدة من `StrokePainter` على جهاز**؛ الملفات المفحوصة أعلاه مولّدة من نفس كود المصدرات في النواة عبر JVM.
- **لم تُفكَّك شيفرة DEX/DEX المتقدمة** في Concepts (أداة JADX غير متاحة في البيئة)؛ التحليل اعتمد على الموارد والسلاسل والملفات المستخرجة، لذا قد توجد سلوكيات داخلية غير مكتشفة في التطبيق الأصلي.
- **لا تكافؤ 100% مع Concepts**؛ راجع `FEATURE_MATRIX.md` للفجوات (المزامنة السحابية، المتاجر، المجلدات، أدوات القياس، الخامات الأصلية، محررات HSL/RGB ومكتبة COPIC، إلخ).
- **البناء debug فقط**؛ لم يُنشأ بناء release موقّع بمفتاح إنتاج.

---

## 8) محتويات حزمة التسليم `Roploop-v4.0`

```text
Roploop-v4.0/
├── app-debug.apk                 ← APK جاهز للتثبيت (توقيع debug)
├── README.md                     ← دليل شامل بالعربية
├── VERIFICATION.md               ← هذا التقرير
├── FEATURE_MATRIX.md             ← مصفوفة التغطية مقابل Concepts 2024.06.5
├── previews/                     ← 11 معاينة ومخرج تصدير حقيقي
│   ├── artwork_demo.png, brushes.png, canvas.png, papers.png, shapes.png, shapes_auto.png, wheel.png
│   └── sample.svg, sample_vector.pdf, sample.dxf, sample.psd
├── source/                       ← المصدر النظيف (بدون build أو local.properties)
│   ├── app/src/...
│   ├── tools/Preview.java
│   ├── gradle/ (wrapper), gradlew, gradlew.bat
│   ├── build.gradle.kts, settings.gradle.kts, gradle.properties
│   ├── app/build.gradle.kts
│   └── README.md, VERIFICATION.md, FEATURE_MATRIX.md
└── Roploop-v4.0-source.zip       ← أرشيف المصدر النظيف
```

طريقة التثبيت على جهاز متصل (اختياري):

```bat
adb install app-debug.apk
```

---

## 9) إعادة التحقق في مستودع `concept` (2026-12-29)

أُعيد التحقق من النسخة الكاملة المنشورة في المستودع الجديد `concept`:

- نُسخ المصدر النظيف كاملاً إلى مجلد مؤقت مستقل (`concept-verify`) وبُني من الصفر:
  `gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug` → `BUILD SUCCESSFUL in 36s`.
- النتيجة: **223 اختباراً ناجحاً، 0 فشل، 0 أخطاء** في 23 صنفاً (مطابقة لتقرير ما قبل التسليم).
- حزمة APK المبنية حديثاً: 1,073,515 بايت، وجميع مدخلاتها الـ41 (الأسماء والأحجام وCRC32) مطابقة لحزمة `app-debug.apk` المسلَّمة في المستودع؛ اختلاف بصمة SHA-256 سببه اختلاف ضغط ZIP بين البناءين وليس اختلاف المحتوى.
- `apksigner verify`: `Verifies` بمخطط v2 لكلٍّ من الحزمة المسلَّمة والحزمة المبنية حديثاً.
- محتوى المستودع على GitHub طابق مجلد التسليم المحلي: 116 ملفاً (بصمات SHA-256) بما فيها ملفات المصدر والاختبارات والوثائق والمعاينات الأحد عشر وحزمة APK.

### تحديث الميزات اللاحق (الدفعة الثانية)

بعد الدفعة الأولى أُضيفت ثلاث ميزات كانت مدرجة ضمن الفجوات، مع اختباراتها وتحديث الوثائق:

1. **منتقي اللون من اللوحة (Eyedropper):** زر في لوحة الألوان → لمسة على اللوحة ترسم المشهد الحالي مؤقتاً في صورة وتقرأ لون البكسل ثم تطبّقه على الأداة (ويُلغى تلقائياً عند تغيير الأداة أو فتح/إغلاق اللوحة).
2. **استيراد PDF:** منتقي الملفات يقبل `image/*` و`application/pdf`؛ تُعرض الصفحة الأولى المتجهة عبر `PdfRenderer` بدقة 1600 بكسل للضلع الأكبر (تكبير/تصغير) وتُضاف كصورة قابلة للتحريك والتحديد مثل أي صورة مستوردة.
3. **PSD متعدد الطبقات:** `PsdWriter.writeLayers` يكتب صورة مسطحة + قدرة على طبقات متعددة (Alpha/R/G/B مقصوصة على مستطيل المحتوى غير الشفاف، علم الإخفاء، اسم Pascal + كتلة `luni` للأسماء العربية). و`Exports.psd` يضيف خلفية الورق (إلا للورق الشفاف) + طبقة لكل طبقة رسم باسمها وظهورها، مع حساب الحدود من جميع الطبقات. أُضيفت 3 اختبارات في `PsdWriterTest` تفكّ الملف وتتحقق من البنية والقنوات والقصّ والاسم العربي، وامتداد تحقق لـ`contentBounds(visibleOnly=false)` في `SketchExtensionsTest`.

نتيجة البناء بعد التحديث:

```text
الأمر: .\gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug
النتيجة: BUILD SUCCESSFUL
الاختبارات: 226 اختباراً، 0 فشل، 0 أخطاء (23 صنفاً؛ PsdWriterTest أصبح 7 اختبارات)
APK: 1,079,823 بايت
SHA-256: 9B9A1B63B0511A62E0431BC0B14795BDDBE94D3AF39767FC79CC2805237B8B1A
apksigner verify: Verifies (v2)
```

- حُدّثت مفاتيح النصوص إلى 229 مفتاحاً متطابقاً في اللغتين، وحُدّثت `README.md` و`FEATURE_MATRIX.md` و`SHA256SUMS.txt` وحزمة `app-debug.apk` في المستودع، ثم دُفعت التغييرات إلى الفرع `main`.

## 10) ما الذي يعنيه «النسخ الكامل» هنا؟

المستودع `concept` يحتوي **كل** ملفات المشروع القابلة للبناء والتحقق (المصدر، الاختبارات، الأدوات، المعاينات، الوثائق، وحزمة APK محدّثة)، لكنه يظل إعادة تنفيذ مستقلة (Clean-Room) لتطبيق Concepts ولا يحتوي أي كود أو أصول من التطبيق الأصلي. الفجوات المتبقية مقارنةً بـ Concepts 2024.06.5 موثقة صراحةً في `FEATURE_MATRIX.md` (المزامنة السحابية، المتاجر، المجلدات، أدوات القياس والمساطر، خامات الفرش الأصلية، مكتبة COPIC ومحررات HSL/RGB الرقمية، الصيغة ‎`.concepts`‎ الأصلية، خيارات التصدير المتقدمة، وغيرها). الميزات الجديدة (Eyedropper، استيراد PDF، PSD متعدد الطبقات) لم تُختبر على جهاز فعلي في هذه البيئة، بل بُنيت واجتازت اختبارات JVM المتاحة.
