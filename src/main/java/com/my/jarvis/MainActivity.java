package com.my.jarvis;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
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
        // после открытия приложения или поиска микрофон не включаем
        again = !(c.startsWith("открой ") || c.startsWith("запусти ") || c.startsWith("найди "));
        try {
            if (c.contains("фонар")) {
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
