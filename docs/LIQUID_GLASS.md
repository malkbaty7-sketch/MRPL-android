# الزجاج السائل في MRPL

واجهة MRPL الرئيسية صارت تعتمد نمط **الزجاج السائل**: خلفية تدرّج بنفسجي/نحاسي، وأسطح شبه
شفافة ذات حدّ لامع، وأيقونات خطية نحاسية مرسومة خصيصًا للتطبيق.

![الشاشة الرئيسية — الوضع الفاتح](images/glass-light.png)
![الشاشة الرئيسية — الوضع الداكن](images/glass-dark.png)

## كيف بُني النمط

| الطبقة | الملف |
| --- | --- |
| ألوان الزجاج (فاتح) | `app/src/main/res/values/colors_glass.xml` |
| ألوان الزجاج (داكن) | `app/src/main/res/values-night/colors_glass.xml` |
| خلفية التدرّج | `app/src/main/res/drawable/lg_mesh_background.xml` |
| السطح الزجاجي | `app/src/main/res/drawable/lg_glass_surface.xml` |
| السطح الزجاجي (كبسولة) | `app/src/main/res/drawable/lg_glass_surface_round.xml` |
| السطح المعتم | `app/src/main/res/drawable/lg_glass_opaque.xml` |
| بطاقات Bento | `lg_glass_tile.xml`, `lg_glass_tile_emerald.xml`, `lg_glass_tile_indigo.xml` |
| السمة | `GlassMainTheme` في `values/styles.xml` |
| منطق الاختيار | `app/src/main/java/is/xyz/mpv/GlassAppearance.kt` |

السمة `GlassMainTheme` ترث `FilePickerTheme` (أي `Theme.AppCompat`) وتضيف:

* `android:windowBackground` = خلفية التدرّج،
* أشرطة نظام شفافة مع لون أيقونات مطابق للوضع الفاتح/الداكن،
* `android:buttonStyle` زجاجي بدل زر AppCompat الافتراضي،
* إلغاء شريط الإجراءات (`windowActionBar=false`) لأن الشاشة لها ترويسة زجاجية خاصة بها.

**لا يوجد Compose ولا Material3 في هذه الشاشة** — كل شيء XML + ViewBinding، تماشيًا مع بنية MRPL.

## "الزجاج" بدون blur

أندرويد لا يوفّر ضبابية خلفية حقيقية في XML بلا `RenderEffect` (أندرويد 12+) أو مكتبة خارجية.
لذلك بُني الإحساس الزجاجي من ثلاث طبقات مرسومة:

1. **تدرّج داخلي رأسي** (`lg_glass_top` → `lg_glass_bottom`) يحاكي انعكاس الضوء على السطح،
2. **حدّ لامع 1dp** (`lg_glass_stroke_top`) يرسم حافة الزجاج،
3. **شفافية جزئية** تسمح لخلفية التدرّج والهالات اللونية بالظهور من تحت السطح.

النتيجة: سطح يُقرأ كزجاج على كل إصدارات أندرويد المدعومة (minSdk 23) دون أي تكلفة معالجة.

## الخيارات في الإعدادات

تظهر شاشة **المظهر والإحساس** أول عناصر `preferences_root.xml`:

| الخيار | المفتاح | القيمة الافتراضية |
| --- | --- | --- |
| واجهة الزجاج السائل | `glass_theme` | مفعّل |
| نمط الزجاج | `glass_style` = `liquid` / `simple` | `liquid` |
| تقليل الشفافية | `reduce_transparency` | معطّل |

عند اختيار **بسيط** أو تفعيل **تقليل الشفافية** تستبدل `GlassAppearance.surfaceDrawable` كل سطح
زجاجي بـ `lg_glass_opaque` وتستبدل خلفية التدرّج بخلفية لون واحد (`lg_mesh_flat`) — أي أن الواجهة
تعود معتمة تمامًا مع الحفاظ على نفس التخطيط. التغيير يظهر فورًا لأن `MainScreenFragment.onResume`
يعيد تطبيق المظهر.

## الأيقونات

مجموعة `ic_lg_*_24dp` — 15 أيقونة على شبكة 24dp بخط 1.9dp وحدود مستديرة، متسقة بصريًا مع شعار
`mpv_logo.xml`:

![مجموعة الأيقونات](images/glass-icons.png)

* اللون يأتي من `?attr/colorControlNormal` لذا تعمل في الفاتح والداكن دون نسخ إضافية.
* الأيقونات الاتجاهية (`ic_lg_chevron_24dp`) تستخدم `android:autoMirrored` بدل قلب الاتجاه يدويًا،
  فتعمل في العربية والإنجليزية تلقائيًا.

## دعم RTL والوضع الداكن

* لا يوجد أي `LayoutDirection.Rtl` مفروض؛ التخطيط يستخدم `paddingStart/paddingEnd` و`layout_marginStart`
  فيتبع لغة الجهاز تلقائيًا.
* كل ألوان الزجاج لها مقابل في `values-night`، و`GlassAppearance.applyToWindow` يضبط لون أيقونات
  شريط الحالة حسب وضع النظام.
