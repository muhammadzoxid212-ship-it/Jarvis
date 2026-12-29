package com.my.jarvis;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private TextView text;
    private TextToSpeech tts;
    private boolean again = false;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(48, 48, 48, 48);
        box.setBackgroundColor(Color.rgb(10, 14, 24));

        text = new TextView(this);
        text.setText("Jarvis готов.\n\nСкажи: «открой ютуб», «таймер на 5 минут», «включи фонарик»");
        text.setTextColor(Color.WHITE);
        text.setTextSize(20);
        text.setGravity(Gravity.CENTER);
        box.addView(text);

        Button mic = new Button(this);
        mic.setText("ГОВОРИТЬ");
        mic.setTextSize(24);
        mic.setOnClickListener(v -> listen());
        box.addView(mic, new LinearLayout.LayoutParams(-1, 240));
        setContentView(box);

        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(new Locale("ru", "RU"));
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onError(String id) { }
                @Override public void onDone(String id) {
                    // после ответа слушаем снова, только если Jarvis на экране
                    text.postDelayed(() -> {
                        if (again && hasWindowFocus()) {
                            again = false;
                            listen();
                        }
                    }, 500);
                }
            });
        });
    }

    private void listen() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU");
        try {
            startActivityForResult(i, 1);
        } catch (Exception e) {
            say("На телефоне нет распознавания речи. Установите приложение Google.");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != 1 || result != RESULT_OK || data == null) return;
        ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (words != null && !words.isEmpty()) run(words.get(0));
    }

    private void run(String heard) {
        String c = heard.toLowerCase(new Locale("ru")).replace('ё', 'е').replace("джарвис", "").trim();
        if (c.equals("стоп") || c.equals("хватит")) {
            again = false;
            say("Хорошо, молчу");
            return;
        }
        // если уходим из Jarvis, микрофон не включаем
        again = !(c.startsWith("открой ") || c.startsWith("запусти ") || c.startsWith("найди ")
                || c.startsWith("позвони ") || c.contains("домой") || c.contains("вай фай")
                || c.contains("wi-fi") || c.contains("wifi") || c.contains("блютуз")
                || c.contains("bluetooth"));
        try {
            if (c.startsWith("позвони ")) {
                call(c.substring(8).trim());
            } else if (c.contains("домой") || c.contains("главный экран")) {
                say("Выхожу на главный экран");
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            } else if (c.contains("вай фай") || c.contains("wi-fi") || c.contains("wifi")) {
                say("Открываю вай фай");
                startActivity(new Intent("android.settings.panel.action.WIFI"));
            } else if (c.contains("блютуз") || c.contains("bluetooth")) {
                say("Открываю блютуз");
                startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
            } else if (c.contains("громче")) {
                volume(AudioManager.ADJUST_RAISE, "Сделал громче");
            } else if (c.contains("тише")) {
                volume(AudioManager.ADJUST_LOWER, "Сделал тише");
            } else if (c.contains("ярче") || (c.contains("яркость") && c.contains("максим"))) {
                brightness(c.contains("максим") ? 255 : 60, "Сделал ярче");
            } else if (c.contains("темнее") || (c.contains("яркость") && c.contains("миним"))) {
                brightness(c.contains("миним") ? -255 : -60, "Сделал темнее");
            } else if (c.contains("фонар")) {
                torch(!c.contains("выключ"));
            } else if (c.contains("таймер")) {
                timer(c);
            } else if (c.contains("будильник")) {
                alarm(c);
            } else if (c.startsWith("открой ") || c.startsWith("запусти ")) {
                open(c.substring(c.indexOf(' ') + 1).trim());
            } else if (c.startsWith("найди ")) {
                say("Ищу");
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://www.google.com/search?q=" + Uri.encode(c.substring(6)))));
            } else if (c.contains("который час") || c.contains("сколько времени")) {
                say("Сейчас " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
            } else {
                say("Пока не знаю такую команду: " + heard);
            }
        } catch (Exception e) {
            say("Не получилось выполнить команду");
        }
    }

    private void torch(boolean on) throws Exception {
        CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
        for (String id : cm.getCameraIdList()) {
            Boolean flash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (flash != null && flash) {
                cm.setTorchMode(id, on);
                say(on ? "Фонарик включен" : "Фонарик выключен");
                return;
            }
        }
        say("Фонарик не найден");
    }

    private void timer(String c) {
        Matcher m = Pattern.compile("(\\d+)\\s*(сек|мин|час)").matcher(c);
        int seconds = 0;
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            seconds += m.group(2).equals("час") ? n * 3600 : m.group(2).equals("мин") ? n * 60 : n;
        }
        if (seconds == 0 && c.contains("минуту")) seconds = 60;
        if (seconds == 0) {
            say("Скажите, например: таймер на 5 минут");
            return;
        }
        say("Ставлю таймер");
        startActivity(new Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
    }

    private void alarm(String c) {
        Matcher m = Pattern.compile("(\\d{1,2})(?:[:. ](\\d{2}))?").matcher(c);
        if (!m.find()) {
            say("Скажите, например: будильник на 7:30");
            return;
        }
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if ((c.contains("вечера") || c.contains(" дня")) && h < 12) h += 12;
        if (h > 23 || min > 59) {
            say("Не понял время");
            return;
        }
        say(String.format(Locale.US, "Ставлю будильник на %d:%02d", h, min));
        startActivity(new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, min)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true));
    }

    private void open(String name) {
        String wanted = name.replace("ютуб", "youtube").replace("телеграм", "telegram")
                .replace("ватсап", "whatsapp").replace("хром", "chrome").replace("гитхаб", "github");
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo app : getPackageManager().queryIntentActivities(main, 0)) {
            String label = app.loadLabel(getPackageManager()).toString().toLowerCase().replace('ё', 'е');
            if (label.contains(wanted) || label.contains(name)) {
                say("Открываю " + label);
                startActivity(getPackageManager().getLaunchIntentForPackage(app.activityInfo.packageName));
                return;
            }
        }
        say("Не нашел приложение " + name);
    }

    private void volume(int direction, String answer) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        for (int i = 0; i < 2; i++) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
        }
        say(answer);
    }

    private void brightness(int step, String answer) throws Exception {
        if (!Settings.System.canWrite(this)) {
            again = false;
            say("Разрешите Jarvis менять настройки и повторите команду");
            startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        int now = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        int value = Math.max(10, Math.min(255, now + step));
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
        Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, value);
        say(answer);
    }

    private void call(String name) {
        if (checkSelfPermission("android.permission.READ_CONTACTS") != PackageManager.PERMISSION_GRANTED) {
            again = false;
            requestPermissions(new String[]{"android.permission.READ_CONTACTS"}, 2);
            say("Разрешите доступ к контактам и повторите команду");
            return;
        }
        // убираем окончание: «маме» найдет контакт «Мама»
        String stem = name.length() > 3 ? name.substring(0, name.length() - 1) : name;
        String number = null;
        String found = null;
        try (Cursor cur = getContentResolver().query(Phone.CONTENT_URI,
                new String[]{Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                String n = cur.getString(0);
                if (n == null) continue;
                String low = n.toLowerCase(new Locale("ru")).replace('ё', 'е');
                if (low.equals(name)) {
                    found = n;
                    number = cur.getString(1);
                    break;
                }
                if (number == null && low.startsWith(stem)) {
                    found = n;
                    number = cur.getString(1);
                }
            }
        }
        if (number == null) {
            say("Не нашел контакт " + name);
            return;
        }
        say(found + ". Нажмите кнопку вызова");
        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))));
    }

    private void say(String s) {
        text.setText(s);
        if (tts != null) tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "jarvis");
    }

    @Override
    protected void onDestroy() {
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }
}
