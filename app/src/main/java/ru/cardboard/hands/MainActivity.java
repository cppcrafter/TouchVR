package ru.cardboard.hands;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.SensorManager;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.*;

import android.os.Handler;
import android.os.Looper;

public final class MainActivity extends Activity {
    private static final int REQUEST_CAMERA = 14;
    private VrMonoRecorder screenRecorder;
    private static final int BACKGROUND = 0xff0b0b0d, CARD = 0xff19191e;
    private static final int TEXT = 0xfff1f0f3, SECONDARY = 0xffb6b4c2, ACCENT = 0xffb49bff;
    private SharedPreferences prefs;
    private SensorManager sensorManager;
    private SpatialHeadTracker headTracker;
    private DisplayManager displays;
    private final DisplayManager.DisplayListener vrDisplayListener=new DisplayManager.DisplayListener(){
        @Override public void onDisplayAdded(int id){}
        @Override public void onDisplayRemoved(int id){}
        @Override public void onDisplayChanged(int id){
            if(inVr&&active&&headTracker!=null&&display().getDisplayId()==id&&cameraRotation!=display().getRotation())
                startTracker();
        }
    };
    private boolean active, inVr, pendingEnter, glResumed;
    private volatile int cameraGeneration;
    private int cameraRotation = -1;
    private GLSurfaceView gl;
    private VRRenderer scene;
    private VrBrowser browser;
    private HandTracker tracker;
    private boolean resumeEnter;
    private TextView permission;
    private Toast currentToast;
    private int ipdMm, diagonalTenths;
    private boolean medium, calibrateOnEntry;
    private String language = "en";
    private String tr(String ru,String en,String pt,String id){ return TouchLanguage.text(language,ru,en,pt,id); }
    private String ipdText(){return "IPD  "+ipdMm+tr(" мм"," mm"," mm"," mm");}
    private void chooseLanguage(boolean required) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(required ? "Language · Язык · Idioma · Bahasa" : tr("Язык","Language","Idioma","Bahasa"))
                .setItems(new String[]{"English","Русский","Português (Brasil)","Bahasa Indonesia"}, (d,i)->{
                    language = new String[]{"en","ru","pt-BR","id-ID"}[i];
                    prefs.edit().putString("touch-language",language).apply();
                    showMenu();
                }).setCancelable(!required).create();
        dialog.show();
    }
    private void openTelegram() {
        try {
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://t.me/logovo_vibecodaa")));
        } catch (android.content.ActivityNotFoundException e) {
            toast(tr("Не удалось открыть Telegram","Could not open Telegram","Não foi possível abrir o Telegram","Tidak dapat membuka Telegram"));
        }
    }
    private final Handler ui=new Handler(Looper.getMainLooper());
    private static final class CalRequest {
        final int generation;
        final HandAlignment.Calibration calibration=new HandAlignment.Calibration();
        CalRequest(int generation){this.generation=generation;}
    }
    private volatile CalRequest calibration;
    private volatile float alignX,alignY;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("lab-settings", MODE_PRIVATE);
        screenRecorder=new VrMonoRecorder(this,this::recordingStatus);
        ipdMm = Math.max(50, Math.min(78, prefs.getInt("ipd", 63)));
        diagonalTenths = Math.max(40, Math.min(90, prefs.getInt("diagonal", Math.round(estimateDiagonal() * 10))));
        medium = prefs.getBoolean("medium", false);
        sensorManager = getSystemService(SensorManager.class);
        displays=getSystemService(DisplayManager.class);
        String savedLanguage=prefs.getString("touch-language","");
        if(TouchLanguage.valid(savedLanguage))language=savedLanguage;
        showMenu();
        if(!TouchLanguage.valid(savedLanguage))chooseLanguage(true);
    }

    private void showMenu() {
        LinearLayout shell=new LinearLayout(this);
        shell.setOrientation(LinearLayout.HORIZONTAL);
        shell.setBackgroundColor(BACKGROUND);
        shell.setPadding(dp(14),dp(9),dp(14),dp(9));
        ScrollView left=new ScrollView(this),right=new ScrollView(this);
        left.setFillViewport(true);right.setFillViewport(true);
        shell.addView(left,new LinearLayout.LayoutParams(0,-1,1.0f));
        View gap=new View(this);shell.addView(gap,new LinearLayout.LayoutParams(dp(10),1));
        shell.addView(right,new LinearLayout.LayoutParams(0,-1,.93f));

        LinearLayout hero=new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);hero.setGravity(Gravity.TOP);
        hero.setPadding(dp(17),dp(12),dp(16),dp(12));
        left.addView(hero);
        hero.addView(appBrand(36,40));space(hero,6);
        permission=label("",12,SECONDARY);hero.addView(permission);
        hero.addView(button("Telegram ↗",false,this::openTelegram),new LinearLayout.LayoutParams(-1,dp(42)));
        hero.addView(button(tr("Язык","Language","Idioma","Bahasa"),false,()->chooseLanguage(false)),new LinearLayout.LayoutParams(-1,dp(42)));
        hero.addView(label(tr("В шлеме оставайся на месте.","Stay seated in VR.","Permaneça sentado em VR.","Tetap duduk saat menggunakan VR."),11,SECONDARY));
        space(hero,6);
        hero.addView(label(tr(
            "Камера иногда ошибается в жестах. Для точных нажатий попробуй геймпад или Joy-Con, если Android их поддерживает и они уже подключены. В настройках можно выбрать «Маркер» и назначить кнопки.",
            "Camera tracking can misread gestures. For more precise clicks, try a gamepad or Joy-Con if supported and paired with your phone. You can choose Marker mode and map buttons in Settings.",
            "A câmera pode interpretar alguns gestos incorretamente. Para cliques mais precisos, use um controle ou Joy-Con se for compatível e estiver pareado com o celular. Escolha o modo Marcador e atribua botões nas configurações.",
            "Kamera terkadang salah membaca gestur. Untuk klik yang lebih tepat, coba gamepad atau Joy-Con jika didukung dan sudah dipasangkan dengan ponsel. Pilih mode Penanda dan atur tombol di Setelan."
        ),12,SECONDARY));

        LinearLayout options=new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);options.setGravity(Gravity.CENTER_VERTICAL);
        options.setPadding(dp(3),dp(5),dp(4),dp(5));right.addView(options);
        String enterLabel=phoneDisplayEnabled()
            ? tr("Открыть на телефоне","Play on phone","Jogar no celular","Main di ponsel")
            : tr("Войти в VR","Enter VR","Entrar em VR","Masuk ke VR");
        options.addView(button(enterLabel,true,this::enter),new LinearLayout.LayoutParams(-1,dp(49)));
        space(options,6);
        options.addView(button(tr("Настройки","Settings","Configurações","Setelan"),false,this::setupSettings),new LinearLayout.LayoutParams(-1,dp(43)));
        space(options,6);
        options.addView(button(tr("Трекинг и калибровка","Tracking & calibration","Rastreamento e calibração","Pelacakan dan kalibrasi"),false,this::trackingAndCenter),new LinearLayout.LayoutParams(-1,dp(43)));
        space(options,6);
        options.addView(button(tr("О приложении","About","Sobre o app","Tentang aplikasi"),
                false,this::showAbout),new LinearLayout.LayoutParams(-1,dp(43)));
        setContentView(shell);refreshPermission();
    }

    private LinearLayout appBrand(int textSize,int iconSize) {
        LinearLayout brand=new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(this);
        icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconBounds=new LinearLayout.LayoutParams(dp(iconSize),dp(iconSize));
        iconBounds.setMarginEnd(dp(10));
        brand.addView(icon,iconBounds);
        TextView title=label(getString(R.string.app_name),textSize,TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        brand.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        return brand;
    }

    private void showAbout() {
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22),dp(8),dp(22),dp(10));
        scroll.addView(panel);
        panel.addView(appBrand(26,48));
        space(panel,10);
        panel.addView(label(tr(
            "TouchVR превращает телефон Android в VR-систему для Cardboard: камера отслеживает руки, а в виртуальной комнате можно открывать окна, рисовать и играть в песочнице HandLab.",
            "TouchVR turns an Android phone into a Cardboard VR system: the camera tracks your hands, so you can open windows, draw, and play in the HandLab sandbox.",
            "TouchVR transforma um celular Android em um sistema de RV para Cardboard: a câmera rastreia suas mãos para abrir janelas, desenhar e brincar no ambiente HandLab.",
            "TouchVR mengubah ponsel Android menjadi sistem VR untuk Cardboard. Kamera melacak tangan untuk membuka jendela, menggambar, dan bermain di HandLab."
        ),14,SECONDARY));
        space(panel,12);
        panel.addView(label(tr("Создатель","Creator","Criador","Kreator"),15,ACCENT));
        panel.addView(label(tr("Денис","Denis","Denis","Denis")+" (@cppcrafter)",14,TEXT));
        space(panel,12);
        panel.addView(label(tr("Отдельные благодарности","Special thanks","Agradecimentos especiais","Terima kasih khusus"),15,ACCENT));
        panel.addView(label("GPT 6.3 Astra",14,TEXT));
        panel.addView(label(tr("Разработал большинство функций","Developed most features",
                "Desenvolveu a maioria dos recursos","Mengembangkan sebagian besar fitur"),13,SECONDARY));
        space(panel,6);
        panel.addView(label("Roman PhoneMR (@pixelsbs_dev)",14,TEXT));
        panel.addView(label(tr("Разработал 6DoF","Developed 6DoF",
                "Desenvolveu o 6DoF","Mengembangkan 6DoF"),13,SECONDARY));
        new AlertDialog.Builder(this)
            .setTitle(tr("О приложении","About","Sobre o app","Tentang aplikasi"))
            .setView(scroll)
            .setPositiveButton(tr("Закрыть","Close","Fechar","Tutup"),null)
            .show();
    }

    private void trackingAndCenter() {
        new AlertDialog.Builder(this).setTitle(tr("Трекинг руки","Hand tracking","Rastreamento da mão","Pelacakan tangan"))
                .setItems(new String[]{tr("Калибровать центр руки","Calibrate hand center","Calibrar centro da mão","Kalibrasi pusat tangan"),tr("Смещение, One Euro и жесты","Offset, One Euro & gestures","Deslocamento, One Euro e gestos","Pergeseran, One Euro, dan gestur")},(d,i)->{
                    if(i==0){if(!handCalibrationAllowed())return;calibrateOnEntry=true;requestCamera(true);}
                    else trackingSettings();
                }).show();
    }

    private static final String[] PAD_KEYS={"pad-select","pad-back","pad-recenter"};
    private static final int[] PAD_DEFAULTS={KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_BUTTON_Y};
    private int heldPadDevice=-1, heldPadKey=KeyEvent.KEYCODE_UNKNOWN;

    private int inputMode() { return prefs.getInt("pointer-input",0)==1?1:0; }
    private int padKey(int action) { return prefs.getInt(PAD_KEYS[action],PAD_DEFAULTS[action]); }
    private void bindPadKey(int action,int key) {
        int old=padKey(action);
        SharedPreferences.Editor edit=prefs.edit();
        for(int i=0;i<PAD_KEYS.length;i++) if(i!=action && padKey(i)==key)edit.putInt(PAD_KEYS[i],old);
        edit.putInt(PAD_KEYS[action],key).apply();
    }
    private static boolean isControllerKey(KeyEvent event) {
        if(event.isFromSource(InputDevice.SOURCE_GAMEPAD)||event.isFromSource(InputDevice.SOURCE_JOYSTICK))return true;
        InputDevice device=event.getDevice();
        // Some small Bluetooth remotes identify as external keyboards.
        return device!=null && !device.isVirtual() && device.isExternal() && event.isFromSource(InputDevice.SOURCE_KEYBOARD);
    }
    private static boolean canBindControllerKey(int key) {
        return key!=KeyEvent.KEYCODE_UNKNOWN && key!=KeyEvent.KEYCODE_HOME && key!=KeyEvent.KEYCODE_POWER
            && key!=KeyEvent.KEYCODE_BACK && key!=KeyEvent.KEYCODE_ESCAPE && key!=KeyEvent.KEYCODE_VOLUME_UP
            && key!=KeyEvent.KEYCODE_VOLUME_DOWN && key!=KeyEvent.KEYCODE_VOLUME_MUTE;
    }
    private static String padKeyName(int key) { return KeyEvent.keyCodeToString(key).replace("KEYCODE_","").replace("BUTTON_","").replace('_',' '); }

    private void inputSettings() {
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16),dp(8),dp(16),dp(8));scroll.addView(panel);
        RadioGroup modes=new RadioGroup(this);final int[] ids={View.generateViewId(),View.generateViewId()};
        String[] modeNames={tr("Рука","Hand","Mão","Tangan"),tr("Маркер","Marker","Marcador","Penanda")};
        for(int i=0;i<ids.length;i++) modes.addView(radio(ids[i],modeNames[i]));
        modes.check(ids[inputMode()]);
        modes.setOnCheckedChangeListener((group,id)->{
            for(int i=0;i<ids.length;i++) if(ids[i]==id)prefs.edit().putInt("pointer-input",i).apply();
        });
        panel.addView(modes);
        panel.addView(label(tr("Используй встроенный маркер шириной 60 мм. Наводи маркером, нажимай и удерживай кнопкой геймпада.",
                "Use the supplied 60 mm marker to aim. Click and hold with a gamepad button.",
                "Use o marcador de 60 mm fornecido para mirar. Clique e segure com um botão do controle.",
                "Gunakan penanda 60 mm bawaan untuk membidik. Klik dan tahan dengan tombol gamepad."),13,SECONDARY));
        String[] actions={
            tr("Нажать / захватить","Select / grab","Selecionar / agarrar","Pilih / genggam"),
            tr("Назад","Back","Voltar","Kembali"),
            tr("Центрировать","Recenter","Recentralizar","Pusatkan ulang")};
        TextView[] names=new TextView[3];
        for(int i=0;i<actions.length;i++){
            final int action=i;
            names[i]=button(actions[i]+": "+padKeyName(padKey(i)),false,()->capturePadKey(action,actions,names));
            panel.addView(names[i]);
        }
        new AlertDialog.Builder(this).setTitle(tr("Управление","Controls","Controles","Kontrol")).setView(scroll)
            .setPositiveButton(tr("Готово","Done","Concluir","Selesai"),null).show();
    }
    private void toggleRecording() {
        if(inVr&&active&&screenRecorder!=null)screenRecorder.toggle();
        syncRecordingState();
    }

    private void syncRecordingState() {
        if(scene!=null&&screenRecorder!=null)scene.setRecording(screenRecorder.isRecording());
    }

    private void recordingStatus(String status) {
        runOnUiThread(()->{
            syncRecordingState();
            if(!isDestroyed()&&status!=null&&!status.isEmpty())toast(localizedRecordingStatus(status));
        });
    }

    private String localizedRecordingStatus(String status) {
        switch(status){
            case "Screen recording unavailable":return tr("Запись экрана недоступна","Screen recording unavailable","Gravação de tela indisponível","Perekaman layar tidak tersedia");
            case "Could not open recording permission":return tr("Не удалось открыть запрос на запись","Could not open recording permission","Não foi possível solicitar permissão para gravar","Permintaan izin perekaman tidak dapat dibuka");
            case "Screen recording not allowed":return tr("Запись экрана не разрешена","Screen recording not allowed","Gravação de tela não autorizada","Izin perekaman layar tidak diberikan");
            case "Could not start screen recording":return tr("Не удалось начать запись","Could not start screen recording","Não foi possível iniciar a gravação","Perekaman layar tidak dapat dimulai");
            case "Recording screen":return tr("Идёт запись экрана","Recording screen","Gravando a tela","Sedang merekam layar");
            case "Recording failed":return tr("Ошибка записи экрана","Recording failed","Falha na gravação de tela","Perekaman layar gagal");
            case "Saved to Movies/TouchVR":return tr("Видео сохранено в Movies/TouchVR","Saved to Movies/TouchVR","Vídeo salvo em Movies/TouchVR","Video disimpan ke Movies/TouchVR");
            case "Saved to TouchVR app Movies folder":return tr("Видео сохранено в папке Movies приложения TouchVR","Saved to TouchVR app Movies folder","Vídeo salvo na pasta Movies do app TouchVR","Video disimpan ke folder Movies aplikasi TouchVR");
            case "Recording was too short or not saved":return tr("Запись слишком короткая или не сохранилась","Recording was too short or not saved","A gravação foi curta demais ou não foi salva","Rekaman terlalu singkat atau tidak tersimpan");
            default:return status;
        }
    }

    private void capturePadKey(int action,String[] actions,TextView[] names) {
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(actions[action])
            .setMessage(tr("Нажми и отпусти кнопку подключённого геймпада.","Press and release a button on the connected gamepad.",
                "Pressione e solte um botão do controle conectado.","Tekan dan lepaskan tombol pada gamepad yang terhubung."))
            .setNegativeButton(tr("Отмена","Cancel","Cancelar","Batal"),null).create();
        dialog.setOnKeyListener((d,key,event)->{
            if(!isControllerKey(event)||!canBindControllerKey(key)) return false;
            if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled()){
                bindPadKey(action,key);
                for(int i=0;i<names.length;i++)names[i].setText(actions[i]+": "+padKeyName(padKey(i)));
                dialog.dismiss();
            }
            return true;
        });
        dialog.show();
    }
    private void releasePad() {
        if(heldPadDevice!=-1 && scene!=null)scene.setGamepadSelect(false);
        heldPadDevice=-1;heldPadKey=KeyEvent.KEYCODE_UNKNOWN;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        VRRenderer current=scene;
        if(!inVr || !active || current==null || !isControllerKey(event))return super.dispatchKeyEvent(event);
        int key=event.getKeyCode(),device=event.getDeviceId();
        if(event.getAction()==KeyEvent.ACTION_UP && heldPadDevice==device && heldPadKey==key){
            releasePad();
            return true;
        }
        int action=-1;
        for(int i=0;i<PAD_KEYS.length;i++) if(key==padKey(i)){action=i;break;}
        if(action<0)return super.dispatchKeyEvent(event);
        if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0){
            if(action==0 && heldPadDevice==-1){
                heldPadDevice=device;heldPadKey=key;
                current.setGamepadSelect(true);
            } else if(action==1){releasePad();current.gamepadBack();}
            else if(action==2){releasePad();current.recenter();}
        }
        return true;
    }

    private static final String PHONE_DISPLAY_SETTING = "phone-display-16x9";

    private boolean phoneDisplayEnabled() {
        return prefs.getBoolean(PHONE_DISPLAY_SETTING,false);
    }

    private void addDisplayMode(LinearLayout options) {
        options.addView(label(tr("Режим экрана","Display mode","Modo de exibição","Mode tampilan"),15,TEXT));
        RadioGroup formats=new RadioGroup(this);
        formats.setOrientation(LinearLayout.VERTICAL);
        int cardboardId=View.generateViewId(), phoneId=View.generateViewId();
        formats.addView(radio(cardboardId,tr("Cardboard: два изображения","Cardboard: two views",
            "Cardboard: duas imagens","Cardboard: dua tampilan")));
        formats.addView(radio(phoneId,tr("Телефон 16:9: одно изображение","Phone 16:9: single view",
            "Celular 16:9: imagem única","Ponsel 16:9: satu tampilan")));
        formats.check(phoneDisplayEnabled()?phoneId:cardboardId);
        formats.setOnCheckedChangeListener((group,id)->{
            if(id==cardboardId||id==phoneId)prefs.edit().putBoolean(PHONE_DISPLAY_SETTING,id==phoneId).apply();
        });
        options.addView(formats);
        options.addView(label(tr("Режим телефона для игры без шлема. IPD влияет только на Cardboard.",
            "Phone mode is for playing without a headset. IPD only affects Cardboard.",
            "O modo celular é para jogar sem visor. A DIP só afeta o Cardboard.",
            "Mode ponsel untuk bermain tanpa headset. IPD hanya memengaruhi Cardboard."),12,SECONDARY));
        space(options,8);
    }

    private void setupSettings() {
        ScrollView scroll=new ScrollView(this);
        LinearLayout options=new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setPadding(dp(17),dp(7),dp(17),dp(13));
        scroll.addView(options);
        addDisplayMode(options);
        options.addView(button(tr("Управление","Controls","Controles","Kontrol"),false,this::inputSettings));
        TextView ipd=label(ipdText(),15,TEXT);options.addView(ipd);
        SeekBar ipdBar=new SeekBar(this);ipdBar.setMax(28);ipdBar.setProgress(ipdMm-50);options.addView(ipdBar);
        ipdBar.setContentDescription(tr("Межзрачковое расстояние в миллиметрах","Interpupillary distance in millimeters","Distância interpupilar em milímetros","Jarak antarpupil dalam milimeter"));
        ipdBar.setOnSeekBarChangeListener(new Slider(value->{
            ipdMm=value+50;ipd.setText(ipdText());prefs.edit().putInt("ipd",ipdMm).apply();
        }));
        TextView diagonal=label(diagonalText(),15,TEXT);options.addView(diagonal);
        SeekBar screenBar=new SeekBar(this);screenBar.setMax(50);screenBar.setProgress(diagonalTenths-40);options.addView(screenBar);
        screenBar.setContentDescription(tr("Диагональ экрана","Screen diagonal","Diagonal da tela","Diagonal layar"));
        screenBar.setOnSeekBarChangeListener(new Slider(value->{
            diagonalTenths=value+40;diagonal.setText(diagonalText());prefs.edit().putInt("diagonal",diagonalTenths).apply();
        }));
        slider(options,tr("Поле зрения","Field of view","Campo de visão","Bidang pandang"),"fov-pct",0,100,1,38,"",1,true);
        RadioGroup choices=new RadioGroup(this);choices.setOrientation(LinearLayout.HORIZONTAL);
        int lowId=View.generateViewId(),midId=View.generateViewId();
        choices.addView(radio(lowId,tr("Низкое","Low","Baixa","Rendah")));choices.addView(radio(midId,tr("Среднее","Medium","Média","Sedang")));choices.check(medium?midId:lowId);
        choices.setOnCheckedChangeListener((g,id)->{medium=id==midId;prefs.edit().putBoolean("medium",medium).apply();});
        options.addView(label(tr("Разрешение обработки руки","Hand tracking resolution","Resolução do rastreamento","Resolusi pelacakan tangan"),14,SECONDARY));options.addView(choices);
        if(!hasCamera()){options.addView(button(tr("Разрешить камеру","Allow camera","Permitir câmera","Izinkan kamera"),false,()->requestCamera(false)));space(options,7);}
        new AlertDialog.Builder(this).setTitle(tr("Экран и трекинг головы","Display & head tracking","Tela e rastreamento da cabeça","Layar dan pelacakan kepala")).setView(scroll)
                .setPositiveButton(tr("Готово","Done","Concluir","Selesai"),null).setOnDismissListener(d->showMenu()).show();
    }

    private void refreshPermission() {
        if (permission != null) permission.setText(hasCamera()
                ? ""
                : tr("Разреши доступ к камере для управления в VR.","Allow camera access for VR controls.","Permita o acesso à câmera para os controles de RV.","Izinkan akses kamera untuk kontrol VR."));
    }

    private boolean hasCamera() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCamera(boolean enter) {
        if (hasCamera()) {
            if (enter) beginVr(); else refreshPermission();
            return;
        }
        pendingEnter = enter;
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_CAMERA) return;
        boolean launch = pendingEnter;
        pendingEnter = false;
        refreshPermission();
        if (hasCamera() && launch) beginVr();
        else if (!hasCamera()) {calibrateOnEntry=false;toast(tr("Камера не разрешена. Если Android больше не спрашивает, разреши её в настройках приложения.","Camera access is denied. If Android no longer asks, allow it in app settings.","O acesso à câmera foi negado. Se o Android não perguntar novamente, permita-o nas configurações do app.","Akses kamera ditolak. Jika Android tidak lagi meminta izin, izinkan melalui setelan aplikasi."));}
    }

    private void enter() {calibrateOnEntry=false;requestCamera(true);}


    private void beginVr() {
        if (inVr || !hasCamera()) return;
        if(!active){resumeEnter=true;return;}
        if (!SpatialHeadTracker.supported(sensorManager)) {
            new AlertDialog.Builder(this).setTitle(tr("Нет датчика ориентации","Orientation sensor unavailable","Sensor de orientação indisponível","Sensor orientasi tidak tersedia"))
                    .setMessage(tr("Для VR нужен датчик ориентации или гироскоп.","VR requires an orientation sensor or gyroscope.","O modo VR exige um sensor de orientação ou giroscópio.","VR memerlukan sensor orientasi atau giroskop."))
                    .setPositiveButton(tr("Понятно","OK","OK","Oke"),null).show();
            return;
        }
        inVr = true;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        gl = new GLSurfaceView(this);
        gl.setEGLContextClientVersion(3);
        gl.setEGLConfigChooser(VrMonoRecorder::chooseConfig);
        gl.setPreserveEGLContextOnPause(true);
        scene = new VRRenderer(ipdMm * .001f);
        scene.setSceneRecorder(screenRecorder);
        int environment=prefs.getInt("vr-environment",0);
        scene.setEnvironment(environment>=0&&environment<=3?environment:0);
        scene.setEnvironmentListener(id->{
            if(id>=0&&id<=3)prefs.edit().putInt("vr-environment",id).apply();
        });
        boolean phone=phoneDisplayEnabled();
        scene.setPhoneMode(phone);
        headTracker=new SpatialHeadTracker(sensorManager,display().getRotation(),!phone);
        scene.setHeadTracker(headTracker);
        if(displays!=null)displays.registerDisplayListener(vrDisplayListener,ui);
        scene.setInputMode(inputMode());
        scene.setLanguage(language);
        scene.setLibraryActions(()->runOnUiThread(()->{if(inVr)endVr();}),
            ()->runOnUiThread(this::toggleRecording));
        scene.setDisplayWidthMm(landscapeWidthMm());
        scene.setTuning(tuning());
        scene.setFovDegrees(45f+55f*fovPercent()/100f);
        gl.setRenderer(scene);
        gl.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        gl.setKeepScreenOn(true);
        gl.setContentDescription(tr("VR. Одно касание центрирует вид. Долгое касание калибрует руку.","VR. Tap to recenter. Hold to calibrate the hand.","VR. Toque para recentralizar. Mantenha pressionado para calibrar a mão.","VR. Ketuk untuk memusatkan tampilan. Tekan lama untuk mengalibrasi tangan."));
        gl.setOnClickListener(v -> { if (scene != null) scene.recenter(); });
        gl.setOnLongClickListener(v->{armCalibration();return true;});
        FrameLayout vrRoot=new FrameLayout(this);
        browser=new VrBrowser(this,vrRoot);
        scene.setBrowser(browser);
        vrRoot.addView(gl,new FrameLayout.LayoutParams(-1,-1));
        setContentView(vrRoot);
        findViewById(android.R.id.content).setOnApplyWindowInsetsListener(null);
        findViewById(android.R.id.content).setPadding(0,0,0,0);
        select60Hz();
        immersive(true);
        resumeVr();
        gl.post(this::startTracker);
    }

    private void applyAlignment(int surfaceRotation) {
        alignX=HandAlignment.bounded(prefs.getFloat("auto-x-"+surfaceRotation,0)+prefs.getFloat("manual-x",0),.44f);
        alignY=HandAlignment.bounded(prefs.getFloat("auto-y-"+surfaceRotation,0)+prefs.getFloat("manual-y",0),.38f);
    }
    private boolean handCalibrationAllowed() {
        if(inputMode()!=1)return true;
        toast(tr("Для калибровки руки выбери «Рука».","For hand calibration, choose Hand.",
            "Para calibrar a mão, escolha Mão.","Untuk mengalibrasi tangan, pilih Tangan."));
        return false;
    }
    private void armCalibration() {
        if(!inVr||!active||!handCalibrationAllowed())return;
        if(tracker==null){calibrateOnEntry=true;return;}
        CalRequest request=new CalRequest(cameraGeneration);
        calibration=request;
        toast(tr("Держи открытую ладонь прямо перед камерой на расстоянии 35–65 см. Не двигай руку 3 секунды.","Hold an open palm 35–65 cm in front of the camera for 3 seconds.","Mantenha a palma aberta a 35–65 cm da câmera por 3 segundos.","Tahan telapak tangan terbuka pada jarak 35–65 cm dari kamera selama 3 detik."));
        ui.postDelayed(()->{
            if(calibration==request){calibration=null;toast(tr("Калибровка не завершена. Покажи ладонь при хорошем освещении или задай сдвиг вручную.","Could not calibrate. Show your palm in good light or set the offset manually.","Não foi possível calibrar. Mostre a palma com boa iluminação ou ajuste o deslocamento.","Kalibrasi gagal. Tunjukkan telapak tangan di tempat terang atau atur pergeseran secara manual."));}
        },16_000);
    }
    private void finishCalibration(CalRequest request,int surfaceRotation,float[] correction,VRRenderer target) {
        if(calibration!=request||request.generation!=cameraGeneration||!active||!inVr)return;
        calibration=null;
        prefs.edit().putFloat("auto-x-"+surfaceRotation,correction[0])
                .putFloat("auto-y-"+surfaceRotation,correction[1])
                .remove("manual-x").remove("manual-y").apply();
        applyAlignment(surfaceRotation);
        target.resetHandTracking(); // Avoid interpolating from the old, biased position.
        toast(tr("Центр руки сохранён для этого поворота телефона.","Hand center saved for this screen orientation.","Centro da mão salvo para esta orientação.","Pusat tangan disimpan untuk orientasi layar ini."));
    }
    private TrackingTuning tuning() {
        TrackingTuning d=TrackingTuning.DEFAULT;
        return new TrackingTuning(prefs.getFloat("min-cut",d.minCutoff),prefs.getFloat("beta",d.beta),
                prefs.getFloat("diff-cut",d.derivativeCutoff),prefs.getInt("prediction",d.predictionMs),
                prefs.getFloat("touch-depth",d.touchDepth),prefs.getInt("ok-hold",d.okHoldMs));
    }
    private static TrackingTuning trackingPreset(int i) {
        TrackingTuning d=TrackingTuning.DEFAULT;
        if(i==0)return d;
        return i==1?new TrackingTuning(1.4f,4f,1f,15,d.touchDepth,d.okHoldMs)
            :new TrackingTuning(.9f,2.5f,.7f,5,d.touchDepth,d.okHoldMs);
    }
    private int activeTrackingPreset() {
        TrackingTuning a=tuning();
        for(int i=0;i<3;i++){
            TrackingTuning b=trackingPreset(i);
            if(Math.abs(a.minCutoff-b.minCutoff)<.001f && Math.abs(a.beta-b.beta)<.001f
                && Math.abs(a.derivativeCutoff-b.derivativeCutoff)<.001f && a.predictionMs==b.predictionMs)return i;
        }
        return -1;
    }
    private void pickTrackingPreset(AlertDialog settings, String[] names) {
        String[] entries={
            names[0]+" · "+tr("Следует за рукой быстрее","Follows the hand faster","Segue a mão mais rápido","Mengikuti tangan lebih cepat"),
            names[1]+" · "+tr("Сглаживает мелкое дрожание","Reduces small jitters","Reduz pequenas tremulações","Mengurangi getaran kecil"),
            names[2]+" · "+tr("Меньше дрожания, больше задержка","Less jitter, more delay","Menos tremulação, mais atraso","Lebih sedikit getaran, lebih banyak jeda")
        };
        new AlertDialog.Builder(this).setTitle(tr("Пресет трекинга","Tracking preset","Perfil de rastreamento","Prasetel pelacakan"))
            .setSingleChoiceItems(entries,activeTrackingPreset(),(d,i)->{
                TrackingTuning t=trackingPreset(i);
                prefs.edit().putFloat("min-cut",t.minCutoff).putFloat("beta",t.beta)
                    .putFloat("diff-cut",t.derivativeCutoff).putInt("prediction",t.predictionMs).apply();
                d.dismiss();settings.dismiss();trackingSettings();
            }).setNegativeButton(tr("Отмена","Cancel","Cancelar","Batal"),null).show();
    }

    private void trackingSettings() {
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(18),dp(6),dp(18),dp(12));scroll.addView(panel);
        AlertDialog[] settings=new AlertDialog[1];
        String[] names={
            tr("Быстрый","Responsive","Ágil","Responsif"),
            tr("Сбалансированный","Balanced","Equilibrado","Seimbang"),
            tr("Плавный","Smooth","Suave","Halus")
        };
        panel.addView(button(tr("Пресет трекинга","Tracking preset","Perfil de rastreamento","Prasetel pelacakan"),
            false,()->pickTrackingPreset(settings[0],names)));
        panel.addView(label(tr("Сведи большой и указательный пальцы и отпусти для нажатия. Для перетаскивания удерживай ОК.",
            "Pinch thumb and index finger, then release to click. Hold the pinch to drag.",
            "Junte o polegar e o indicador e solte para clicar. Mantenha o gesto para arrastar.",
            "Satukan ibu jari dan telunjuk lalu lepaskan untuk mengeklik. Tahan gestur untuk menyeret."),13,SECONDARY));
        space(panel,8);
        TrackingTuning defaults=TrackingTuning.DEFAULT;
        panel.addView(label(tr("Если рука уходит вправо, уменьши X. Автокалибровка сохраняется отдельно для двух поворотов телефона.","If the hand drifts right, lower X. Each landscape orientation has its own calibration.","Se a mão desviar para a direita, diminua X. Cada orientação horizontal tem sua própria calibração.","Jika tangan bergeser ke kanan, kurangi X. Setiap orientasi mendatar memiliki kalibrasi tersendiri."),13,SECONDARY));
        slider(panel,tr("Сдвиг руки X","Hand offset X","Deslocamento X","Pergeseran tangan X"),"manual-x",-25,25,1,0,tr(" см"," cm"," cm"," cm"),.01f,false);
        slider(panel,tr("Сдвиг руки Y","Hand offset Y","Deslocamento Y","Pergeseran tangan Y"),"manual-y",-25,25,1,0,tr(" см"," cm"," cm"," cm"),.01f,false);
        space(panel,8);
        panel.addView(label(tr("One Euro. Ниже частота — спокойнее рука в покое; выше β — быстрее догоняет при движении.","One Euro: a lower cutoff steadies the hand at rest; higher β responds faster in motion.","One Euro: uma frequência de corte menor estabiliza a mão em repouso; um β maior acelera a resposta.","One Euro: frekuensi batas yang lebih rendah menstabilkan tangan saat diam; β yang lebih tinggi mempercepat respons saat bergerak."),13,SECONDARY));
        slider(panel,tr("Мин. частота","Min. cutoff","Frequência mín.","Frekuensi batas minimum"),"min-cut",.5f,8,.1f,defaults.minCutoff,tr(" Гц"," Hz"," Hz"," Hz"),1,false);
        slider(panel,tr("Реакция на скорость β","Speed response β","Resposta à velocidade β","Respons kecepatan β"),"beta",0,20,.5f,defaults.beta,"",1,false);
        slider(panel,tr("Сглаживание скорости","Speed smoothing","Suavização da velocidade","Penghalusan kecepatan"),"diff-cut",.4f,5,.1f,defaults.derivativeCutoff,tr(" Гц"," Hz"," Hz"," Hz"),1,false);
        slider(panel,tr("Предсказание","Prediction","Previsão","Prediksi"),"prediction",0,60,1,defaults.predictionMs,tr(" мс"," ms"," ms"," md"),1,true);
        space(panel,8);
        panel.addView(label(tr("Указатель не зависит от расстояния до окна. Увеличь запас, если сложно попасть в плитку.","The pointer works at any window distance. Raise aim tolerance if tiles are hard to select.","O ponteiro funciona a qualquer distância da janela. Aumente a tolerância se for difícil selecionar um item.","Penunjuk berfungsi pada jarak jendela berapa pun. Naikkan toleransi bidikan jika ubin sulit dipilih."),13,SECONDARY));
        slider(panel,tr("Запас наведения","Aim tolerance","Tolerância da mira","Toleransi bidikan"),"touch-depth",3,18,1,10,"",.01f,false);
        slider(panel,tr("Удержание ОК","OK hold","Duração do gesto OK","Durasi gestur OK"),"ok-hold",150,900,50,300,tr(" мс"," ms"," ms"," md"),1,true);
        settings[0]=new AlertDialog.Builder(this).setTitle(tr("Настройки трекинга","Tracking settings","Configurações de rastreamento","Setelan pelacakan")).setView(scroll)
                .setPositiveButton(tr("Готово","Done","Concluir","Selesai"),null).setNeutralButton(tr("Сбросить","Reset","Redefinir","Setel ulang"),(d,w)->{
                    SharedPreferences.Editor e=prefs.edit();
                    for(String key:new String[]{"manual-x","manual-y","min-cut","beta","diff-cut","prediction","touch-depth","ok-hold"})e.remove(key);
                    for(int r=0;r<4;r++){e.remove("auto-x-"+r);e.remove("auto-y-"+r);}
                    e.apply();trackingSettings();
                }).show();
    }
    private void slider(LinearLayout panel,String name,String key,float min,float max,float step,
                        float initial,String unit,float toPreference,boolean integer) {
        TextView title=label("",15,TEXT);panel.addView(title);
        SeekBar bar=new SeekBar(this);bar.setMax(Math.round((max-min)/step));bar.setContentDescription(name);
        float saved=integer?prefs.getInt(key,Math.round(initial)):prefs.getFloat(key,initial*toPreference)/toPreference;
        bar.setProgress(Math.round((saved-min)/step));panel.addView(bar);
        java.util.function.IntConsumer display=p->{
            float value=min+p*step;
            if(!unit.isEmpty()) {
                String shown=Math.abs(value-Math.round(value))<.0001f?Integer.toString(Math.round(value)):
                    String.format(java.util.Locale.forLanguageTag(language),"%.1f",value);
                title.setText(name+"  "+shown+unit);
            } else title.setText(name+"  "+(min<0&&max>0?Math.round(100*value/max):percent(value,min,max))+"%");
        };
        display.accept(bar.getProgress());
        bar.setOnSeekBarChangeListener(new Slider(p->{
            float value=min+p*step;
            if(integer)prefs.edit().putInt(key,Math.round(value)).apply();
            else prefs.edit().putFloat(key,value*toPreference).apply();
            display.accept(p);
        }));
    }

    private void resumeVr() {
        if (!active || !inVr || gl == null) return;
        if (!glResumed) {gl.onResume(); glResumed = true;}
        if(headTracker!=null)headTracker.resume();
    }

    private void startTracker() {
        if (!inVr || !active || !hasCamera() || gl == null) return;
        if (getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE) return;
        int dr = display().getRotation();
        if (tracker != null && cameraRotation == dr) return;
        stopTracker();
        cameraRotation = dr;
        if(headTracker!=null&&headTracker.setDisplayRotation(dr)&&scene!=null)scene.recenter();
        applyAlignment(dr);
        final int token = ++cameraGeneration;
        final VRRenderer target = scene;
        final SpatialHeadTracker spatial=headTracker;
        tracker = new HandTracker(this, medium, hand -> {
            if(token != cameraGeneration)return;
            if(spatial!=null)spatial.setHand(hand);
            target.setHand(HandAlignment.apply(hand,alignX,alignY));
            CalRequest request=calibration;
            if(request!=null && request.generation==token) {
                float[] result=request.calibration.add(hand,System.nanoTime());
                if(result!=null)runOnUiThread(()->finishCalibration(request,dr,result,target));
            }
        }, status -> runOnUiThread(() -> {
            if (inVr && active && token == cameraGeneration && status != null && !status.isEmpty()
                    && (calibration==null || !status.startsWith(tr("Камера ","Camera ","Câmera ","Kamera "))))toast(status);
        }));
        tracker.setLanguage(language);
        tracker.setHandEnabled(inputMode()!=1);
        if(spatial!=null&&!phoneDisplayEnabled())tracker.setHeadFrameListener((image,angle,fx,fy,w,h,realtime)->{
            if(token==cameraGeneration)spatial.cameraFrame(image,angle,fx,fy,w,h,realtime);
        });
        if(inputMode()!=0)tracker.setMarkerListener((x,y,z)->{
            if(token!=cameraGeneration)return;
            if(Float.isFinite(x)&&Float.isFinite(y)&&Float.isFinite(z))target.setMarker(x,y,z);
            else target.clearMarker();
        });
        tracker.start(dr);
        if(calibrateOnEntry){calibrateOnEntry=false;armCalibration();}
    }

    private void stopTracker() {
        ++cameraGeneration;
        calibration=null;
        if (tracker != null) {
            HandTracker previous=tracker;tracker=null;previous.close();
        }
        cameraRotation = -1;
        if(headTracker!=null)headTracker.resetCameraTrack();
        if (scene != null) {scene.resetHandTracking();scene.clearMarker();}
    }

    private void endVr() {
        if(screenRecorder!=null)screenRecorder.stop();
        releasePad();
        inVr = false;
        calibrateOnEntry=false;
        closeHeadTracker();
        if (glResumed && gl != null) gl.onPause();
        glResumed=false;
        stopTracker();
        glResumed = false;
        gl = null; scene = null;
        if(browser!=null){browser.close();browser=null;}
        resetRefreshPreference();
        immersive(false);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        showMenu();
    }

    @Override protected void onResume() {
        super.onResume(); active = true;
        if(browser!=null)browser.pause(false);
        if (inVr) {
            immersive(true);resumeVr();startTracker();
        } else if(resumeEnter) {
            resumeEnter=false;
            ui.post(()->{if(active&&!inVr)beginVr();});
        } else refreshPermission();
    }

    @Override protected void onPause() {
        if(screenRecorder!=null)screenRecorder.onPause();
        releasePad();
        active = false;
        if(browser!=null)browser.pause(true);
        if(headTracker!=null)headTracker.suspend();
        if (glResumed && gl != null) {gl.onPause(); glResumed = false;}
        stopTracker();
        if (currentToast != null) currentToast.cancel();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if(screenRecorder!=null)screenRecorder.destroy();
        if(browser!=null){browser.close();browser=null;}
        stopTracker();
        ui.removeCallbacksAndMessages(null);
        closeHeadTracker();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        if (inVr && scene != null) {
            scene.setDisplayWidthMm(landscapeWidthMm());
            scene.recenter();
            startTracker();
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) releasePad();
        else if (inVr) immersive(true);
    }

    @Override public void onBackPressed() {
        if (inVr) endVr();
        else super.onBackPressed();
    }

    private void closeHeadTracker(){
        if(displays!=null)displays.unregisterDisplayListener(vrDisplayListener);
        if(headTracker!=null){headTracker.close();headTracker=null;}
    }

    private void immersive(boolean vr) {
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            // Target 34 to retain normal inset behavior for the 2D menu. VR gets the edge-to-edge surface.
            getWindow().setDecorFitsSystemWindows(!vr);
            WindowInsetsController ctl = getWindow().getInsetsController();
            if (ctl != null) {
                if (vr) {
                    ctl.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    ctl.hide(WindowInsets.Type.systemBars());
                } else ctl.show(WindowInsets.Type.systemBars());
            }
        } else decor.setSystemUiVisibility(vr ?
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION : 0);
    }

    private void select60Hz() {
        Display d = display();
        Display.Mode running = d.getMode();
        Display.Mode best = null;
        for (Display.Mode m : d.getSupportedModes()) {
            if (m.getPhysicalWidth() != running.getPhysicalWidth() || m.getPhysicalHeight() != running.getPhysicalHeight()) continue;
            if (Math.abs(m.getRefreshRate()-60) > 2) continue;
            if (best == null || Math.abs(m.getRefreshRate()-60) < Math.abs(best.getRefreshRate()-60)) best = m;
        }
        if (best != null) {
            WindowManager.LayoutParams p = getWindow().getAttributes();
            p.preferredDisplayModeId = best.getModeId();
            getWindow().setAttributes(p);
        }
    }

    private void resetRefreshPreference() {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.preferredDisplayModeId = 0;
        getWindow().setAttributes(p);
    }

    private Display display() {return getWindowManager().getDefaultDisplay();}

    private float estimateDiagonal() {
        DisplayMetrics m = new DisplayMetrics(); display().getRealMetrics(m);
        if (m.xdpi <= 0 || m.ydpi <= 0) return 6.4f;
        float d = (float)Math.hypot(m.widthPixels / m.xdpi, m.heightPixels / m.ydpi);
        return d >= 4 && d <= 9 ? d : 6.4f;
    }

    private float landscapeWidthMm() {
        DisplayMetrics m = new DisplayMetrics(); display().getRealMetrics(m);
        float w = Math.max(m.widthPixels, m.heightPixels), h = Math.min(m.widthPixels, m.heightPixels);
        if (w == 0) return 144;
        return 2.54f * diagonalTenths * w / (float)Math.hypot(w,h);
    }

    private String diagonalText() {
        return tr("Размер экрана  ","Screen size  ","Tamanho da tela  ","Ukuran layar  ")+percent(diagonalTenths,40,90)+"%";
    }
    private static int percent(float x,float min,float max){return Math.round(100*(x-min)/(max-min));}
    private int fovPercent(){return Math.max(0,Math.min(100,prefs.getInt("fov-pct",38)));}
    private interface Changed {void run(int value);}
    private static final class Slider implements SeekBar.OnSeekBarChangeListener {
        private final Changed changed;
        Slider(Changed changed) {this.changed=changed;}
        @Override public void onStartTrackingTouch(SeekBar seek) {}
        @Override public void onStopTrackingTouch(SeekBar seek) {}
        @Override public void onProgressChanged(SeekBar seek,int progress,boolean user) {if(user)changed.run(progress);}
    }
    private RadioButton radio(int id,String text) {
        RadioButton r=new RadioButton(this); r.setId(id); r.setText(text);r.setTextColor(TEXT);return r;
    }
    private int dp(float n) {return Math.round(n * getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color, int rounding) {
        GradientDrawable d = new GradientDrawable(); d.setCornerRadius(dp(rounding));d.setColor(color);return d;
    }
    private TextView label(String text, float sp, int color) {
        TextView v=new TextView(this);v.setText(text);v.setTextSize(sp);v.setTextColor(color);
        v.setLineSpacing(dp(2),1.05f);return v;
    }
    private void space(LinearLayout parent,int h) {
        parent.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));
    }
    private Button button(String title,boolean primary,Runnable action) {
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(16);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary?0xff1b1230:TEXT);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(primary?0x26000000:0x33b49bff),
                shape(primary?ACCENT:CARD,16),shape(0xffffffff,16)));
        b.setOnClickListener(v->action.run());return b;
    }
    private void toast(String message) {
        if (currentToast != null) currentToast.cancel();
        currentToast = Toast.makeText(this,message,Toast.LENGTH_LONG);currentToast.show();
    }
}
