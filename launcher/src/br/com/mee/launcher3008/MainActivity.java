package br.com.mee.launcher3008;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.PendingIntent;
import android.Manifest;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.util.Base64;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.view.KeyEvent;
import java.util.List;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.ByteArrayOutputStream;
import android.content.pm.PackageInstaller;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.net.Uri;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;

/** Mostra o protótipo (arquivos dentro do APK) e informa dados da tela e do aparelho ao diagnóstico. */
public class MainActivity extends Activity {
    private WebView web;
    private int errosEnviados;

    /** versão de teste: manda o erro para o computador */
    private static Thread enviarErro(String texto) {
        byte[] corpo;
        try { corpo = texto.getBytes("UTF-8"); } catch (Exception e) { corpo = new byte[0]; }
        return enviar("erro-launcher-" + System.currentTimeMillis() + ".txt", corpo);
    }

    /** {endereço, código} do computador de desenvolvimento; nulo na versão publicada */
    private static String[] pc;

    private void lerPc() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("pc.txt"), "UTF-8"))) {
            pc = new String[] { r.readLine().trim(), r.readLine().trim() };
        } catch (Exception e) {
            pc = null;
        }
    }

    private static Thread enviar(final String nome, final byte[] corpo) {
        Thread envio = new Thread() {
            public void run() {
                if (pc == null) return;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("http://" + pc[0] + ":8793/enviar?n=" + nome).openConnection();
                    c.setConnectTimeout(3000);
                    c.setRequestProperty("X-Codigo", pc[1]);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.getOutputStream().write(corpo);
                    c.getResponseCode();
                } catch (Exception e) { /* sem computador */ }
            }
        };
        envio.start();
        return envio;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        lerPc();
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE }, 7);
        relatarErros();
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(new Intent(this, Carro.class));
        else startService(new Intent(this, Carro.class));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        web.setBackgroundColor(0xff000000);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setHapticFeedbackEnabled(false);
        web.setLongClickable(false);
        web.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { return true; } });
        web.setBackgroundColor(0xff0b0c0e);      // sem clarão branco ao abrir
        s.setUserAgentString(s.getUserAgentString() + " mee3008");   // os servidores de mapa pedem que o app se identifique
        web.addJavascriptInterface(new Aparelho(), "MeeAparelho");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i("MEE3008", m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR && errosEnviados++ < 5)
                    enviarErro(m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
        final String pedida = secao(getIntent());
        if (!pedida.equals("inicio")) web.postDelayed(new Runnable() {
            public void run() { web.evaluateJavascript("window.app && app.ir('" + pedida + "')", null); }
        }, 1500);
    }

    /** só nomes conhecidos entram no JavaScript */
    private static String secao(Intent i) {
        String t = i.getStringExtra("tela");
        for (String s : new String[] { "apps", "nav", "musica", "trip", "carro", "fone", "arq", "msg" }) if (s.equals(t)) return s;
        return "inicio";
    }

    class Aparelho {
        /** apps que aparecem no lançador do Android (nome e pacote; sem ícone) */
        @JavascriptInterface
        public String apps() {
            try {
                PackageManager pm = getPackageManager();
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                JSONArray lista = new JSONArray();
                for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
                    if (r.activityInfo.packageName.equals(getPackageName())) continue;
                    lista.put(new JSONObject().put("pacote", r.activityInfo.packageName).put("nome", r.loadLabel(pm).toString()));
                }
                return lista.toString();
            } catch (Exception e) {
                return "[]";
            }
        }

        @JavascriptInterface
        public boolean abrir(String pacote) {
            Intent i = getPackageManager().getLaunchIntentForPackage(pacote);
            if (i == null) return false;
            if (pacote.equals(Carro.APP_CAN)) Carro.ignorarAte = SystemClock.elapsedRealtime() + 60000;
            startActivity(i);
            return true;
        }

        @JavascriptInterface
        public void arquivos(boolean ligar) {
            Arquivos.tela(ligar);
            if (!ligar) return;
            if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[] { android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        android.Manifest.permission.READ_EXTERNAL_STORAGE }, 7);
            Arquivos.ligar(MainActivity.this);
        }

        @JavascriptInterface
        public String estadoArquivos() { return Arquivos.estado(); }

        @JavascriptInterface
        public void instalar(String nome) {
            final java.io.File f = new java.io.File(Arquivos.pasta(), new java.io.File(nome).getName());
            new Thread() {
                public void run() {
                    try (InputStream e = new java.io.FileInputStream(f)) {
                        instalarApk(e, f.length(), null, "Preparando: ");
                    } catch (Exception erro) {
                        progresso(-1, "");
                        avisar("Não instalou: " + erro.getMessage());
                    }
                }
            }.start();
        }

        @JavascriptInterface
        public String estadoCelular() { return Celular.estado(); }

        @JavascriptInterface
        public void parear(boolean ligado) { Celular.configurar(ligado); }

        @JavascriptInterface
        public void responder(String id, String texto) { Celular.responder(id, texto); }

        @JavascriptInterface
        public boolean ditar() {          // ditado do Google, na própria central
            try {
                startActivityForResult(new Intent("android.speech.action.RECOGNIZE_SPEECH")
                        .putExtra("android.speech.extra.LANGUAGE_MODEL", "free_form")
                        .putExtra("android.speech.extra.LANGUAGE", "pt-BR")
                        .putExtra("android.speech.extra.PROMPT", "Para onde?"), 77);
                return true;
            } catch (Exception semDitado) { return false; }
        }

        @JavascriptInterface
        public boolean temPc() { return pc != null; }

        /** versão de teste: medidas e uma captura da própria launcher vão para o computador */
        @JavascriptInterface
        public void medidas(final String daPagina) {
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        DisplayMetrics m = new DisplayMetrics();
                        getWindowManager().getDefaultDisplay().getRealMetrics(m);
                        String texto = daPagina + "\ncarro=" + semChamada(Carro.json()) + "\nmusica=" + musica().replaceAll("\"capa\":\"[^\"]*\"", "\"capa\":1") + "\ngps=" + gps() + "\nvista=" + web.getWidth() + "x" + web.getHeight()
                                + " display=" + m.widthPixels + "x" + m.heightPixels + " dpi=" + m.densityDpi + " escala=" + web.getScale();
                        enviar("medidas-" + System.currentTimeMillis() + ".txt", texto.getBytes("UTF-8"));
                        if (daPagina.contains("semfoto")) return;      // tela com nome, número ou destino
                        Bitmap b = Bitmap.createBitmap(web.getWidth(), web.getHeight(), Bitmap.Config.ARGB_8888);
                        web.draw(new Canvas(b));
                        ByteArrayOutputStream png = new ByteArrayOutputStream();
                        b.compress(Bitmap.CompressFormat.PNG, 100, png);
                        enviar("captura-" + System.currentTimeMillis() + ".png", png.toByteArray());
                    } catch (Throwable e) {
                        enviarErro("medidas: " + e);
                    }
                }
            });
        }

        /** o que está tocando: primeiro o padrão do Android (Spotify, YT Music...), depois o que a central avisa */
        @JavascriptInterface
        public String musica() {
            JSONObject j = new JSONObject();
            try {
                boolean tocandoAgora = ((AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive();
                MediaController c = sessao();
                j.put("permitido", podeVerMusica());
                JSONObject doCarro = new JSONObject(Carro.json());
                PlaybackState estadoSessao = c == null ? null : c.getPlaybackState();
                // sessão pausada e a central tocando outra coisa (rádio, pendrive, Bluetooth): vale a central
                if (tocandoAgora && doCarro.has("centralTitulo") && !doCarro.isNull("centralTitulo")
                        && (estadoSessao == null || estadoSessao.getState() != PlaybackState.STATE_PLAYING)) c = null;
                MediaMetadata m = c == null ? null : c.getMetadata();
                String titulo = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
                PlaybackState e = c == null ? null : c.getPlaybackState();
                boolean tocando = e != null && e.getState() == PlaybackState.STATE_PLAYING;
                if (titulo != null) {
                    long posicao = e == null ? 0 : e.getPosition();
                    if (tocando) posicao += (long) ((SystemClock.elapsedRealtime() - e.getLastPositionUpdateTime()) * e.getPlaybackSpeed());
                    String fonte = c.getPackageName();
                    try { fonte = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(fonte, 0)).toString(); }
                    catch (Exception semNome) { /* fica o pacote */ }
                    j.put("titulo", titulo).put("artista", m.getString(MediaMetadata.METADATA_KEY_ARTIST)).put("fonte", fonte)
                            .put("tocando", tocando).put("duracao", m.getLong(MediaMetadata.METADATA_KEY_DURATION))
                            .put("posicao", Math.max(0, posicao / 1000 * 1000));
                    String capa = capa(m, titulo);
                    if (capa != null) j.put("capa", capa);
                } else {
                    JSONObject central = new JSONObject(Carro.json());
                    if (!central.isNull("centralTitulo") && central.has("centralTitulo"))
                        j.put("titulo", central.getString("centralTitulo")).put("artista", central.isNull("centralArtista") ? "" : central.optString("centralArtista"))
                                .put("fonte", "Central").put("tocando", tocandoAgora)
                                .put("duracao", central.optLong("centralDur")).put("posicao", Math.min(central.optLong("centralPos"), central.optLong("centralDur")));
                }
            } catch (Exception e) { /* sem música */ }
            return j.toString();
        }

        @JavascriptInterface
        public void musicaComando(String qual) {
            MediaController c = sessao();
            if (c != null) {
                PlaybackState e = c.getPlaybackState();
                if (qual.equals("ant")) c.getTransportControls().skipToPrevious();
                else if (qual.equals("prox")) c.getTransportControls().skipToNext();
                else if (e != null && e.getState() == PlaybackState.STATE_PLAYING) c.getTransportControls().pause();
                else c.getTransportControls().play();
                return;
            }
            int tecla = qual.equals("ant") ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : qual.equals("prox") ? KeyEvent.KEYCODE_MEDIA_NEXT
                    : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, tecla));
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, tecla));
        }

        /** a instrução da rota lida da notificação do Maps/Waze */
        @JavascriptInterface
        public String maps() {
            try {
                JSONObject m = new JSONObject(Carro.json()).optJSONObject("maps");
                if (m == null) m = new JSONObject();
                return m.put("permitido", podeVerMusica()).toString();
            } catch (Exception e) { return "{}"; }
        }

        /** o mapa não abriu: o erro de cada endereço vai para o computador */
        @JavascriptInterface
        public void testarRede() {
            new Thread() {
                public void run() {
                    StringBuilder r = new StringBuilder();
                    for (String u : new String[] { "https://unpkg.com/maplibre-gl@2.4.0/dist/maplibre-gl.js",
                            "https://cdn.jsdelivr.net/npm/maplibre-gl@2.4.0/dist/maplibre-gl.js", "https://tiles.openfreemap.org/planet" }) {
                        try {
                            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                            c.setConnectTimeout(8000);
                            c.setReadTimeout(8000);
                            r.append(u).append(" -> ").append(c.getResponseCode()).append('\n');
                            c.disconnect();
                        } catch (Exception e) {
                            r.append(u).append(" -> ").append(e).append('\n');
                        }
                    }
                    try { enviar("rede-" + System.currentTimeMillis() + ".txt", r.toString().getBytes("UTF-8")); }
                    catch (Exception e) { /* sem computador por perto */ }
                }
            }.start();
        }

        private String semChamada(String json) {
            try {
                JSONObject c = new JSONObject(json);
                c.put("chamada", c.optJSONObject("chamada") != null);
                c.put("maps", c.optJSONObject("maps") != null);
                return c.toString();
            } catch (Exception e) { return "{}"; }
        }

        private String capaDe, capaPronta;

        /** a capa que o app de música publica, reduzida; guardada por faixa */
        private String capa(MediaMetadata m, String titulo) {
            String chave = titulo + "|" + m.getString(MediaMetadata.METADATA_KEY_ARTIST) + "|" + m.getString(MediaMetadata.METADATA_KEY_ALBUM);
            if (chave.equals(capaDe) && capaPronta != null) return capaPronta;
            capaDe = chave;
            capaPronta = null;
            try {
                Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                if (b == null) {
                    String uri = m.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
                    if (uri != null && (uri.startsWith("content:") || uri.startsWith("file:"))) {
                        java.io.InputStream in = getContentResolver().openInputStream(Uri.parse(uri));
                        b = android.graphics.BitmapFactory.decodeStream(in);
                        in.close();
                    }
                }
                if (b == null) return null;
                int lado = Math.max(b.getWidth(), b.getHeight());
                if (lado > 320) b = Bitmap.createScaledBitmap(b, b.getWidth() * 320 / lado, b.getHeight() * 320 / lado, true);
                ByteArrayOutputStream jpg = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 82, jpg);
                capaPronta = "data:image/jpeg;base64," + Base64.encodeToString(jpg.toByteArray(), Base64.NO_WRAP);
            } catch (Exception e) { /* sem capa */ }
            return capaPronta;
        }

        private volatile Location local;
        private boolean ouvindo, pediu;
        private final LocationListener gpsOuvinte = new LocationListener() {
            public void onLocationChanged(Location l) {
                // o GPS manda na posição; a rede só vale se ele estiver calado
                if (local == null || LocationManager.GPS_PROVIDER.equals(l.getProvider())
                        || l.getElapsedRealtimeNanos() - local.getElapsedRealtimeNanos() > 8000000000L) local = l;
            }
            public void onStatusChanged(String p, int s, Bundle b) { }
            public void onProviderEnabled(String p) { }
            public void onProviderDisabled(String p) { }
        };

        /** posição para a navegação; pede a permissão na primeira vez */
        @JavascriptInterface
        public String gps() {
            JSONObject j = new JSONObject();
            try {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                    if (!pediu) {
                        pediu = true;
                        requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 7);
                    }
                    return j.put("erro", "permissao").toString();
                }
                if (!ouvindo) {
                    ouvindo = true;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
                            for (String p : lm.getAllProviders()) {
                                if (p.equals(LocationManager.PASSIVE_PROVIDER)) continue;
                                try {
                                    Location ultima = lm.getLastKnownLocation(p);
                                    if (ultima != null && (local == null || ultima.getTime() > local.getTime())) local = ultima;
                                    lm.requestLocationUpdates(p, 1000, 0, gpsOuvinte);
                                } catch (Exception e) { /* provedor indisponível */ }
                            }
                        }
                    });
                }
                Location l = local;
                if (l == null) return j.put("erro", "semsinal").toString();
                j.put("lat", l.getLatitude()).put("lon", l.getLongitude()).put("precisao", l.getAccuracy())
                        .put("idade", (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1000000000L)
                        .put("fonte", l.getProvider());
                if (l.hasBearing()) j.put("rumo", l.getBearing());
                if (l.hasSpeed()) j.put("vel", l.getSpeed() * 3.6);
            } catch (Exception e) { /* sem posição */ }
            return j.toString();
        }

        private boolean podeVerMusica() {
            String ligados = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return ligados != null && ligados.contains(getPackageName() + "/");
        }

        private MediaController sessao() {
            if (!podeVerMusica()) return null;
            try {
                List<MediaController> todas = ((MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE))
                        .getActiveSessions(new ComponentName(MainActivity.this, Musica.class));
                for (MediaController c : todas) {
                    PlaybackState e = c.getPlaybackState();
                    if (e != null && e.getState() == PlaybackState.STATE_PLAYING) return c;
                }
                return todas.isEmpty() ? null : todas.get(0);
            } catch (Exception e) {
                return null;
            }
        }

        /** o que se sabe do carro agora */
        @JavascriptInterface
        public String carro() {
            try {
                JSONObject j = new JSONObject(Carro.json());
                j.put("trip", new JSONObject(getSharedPreferences("mee", 0).getString("trip", "{}")));
                boolean sobrepor = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(MainActivity.this);
                j.put("sobrepor", sobrepor).put("leitura", Leitura.ativa != null)
                        .put("botao", getSharedPreferences("mee", 0).getBoolean("botao", true))
                        .put("home", getSharedPreferences("mee", 0).getBoolean("home", true))
                        .put("guardarRecentes", getSharedPreferences("mee", 0).getBoolean("recentes", false))
                        .put("recentes", new org.json.JSONArray(getSharedPreferences("mee", 0).getString("chamadas", "[]")));
                return j.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public boolean atualizarTrip() {
            if (Leitura.ativa == null) return false;
            if (!abrirTela(new Intent().setComponent(new ComponentName(Carro.APP_CAN, "com.nwd.can.setting.ui.MainActivity")))
                    && !abrirTela(getPackageManager().getLaunchIntentForPackage(Carro.APP_CAN))) return false;
            runOnUiThread(new Runnable() { public void run() { Leitura l = Leitura.ativa; if (l != null) l.coletar(); } });
            return true;
        }

        @JavascriptInterface
        public void recentes(boolean sim) {
            android.content.SharedPreferences.Editor e = getSharedPreferences("mee", 0).edit().putBoolean("recentes", sim);
            if (!sim) e.remove("chamadas");
            e.apply();
        }

        @JavascriptInterface
        public void home(boolean sim) { getSharedPreferences("mee", 0).edit().putBoolean("home", sim).apply(); }

        @JavascriptInterface
        public void botao(boolean sim) { getSharedPreferences("mee", 0).edit().putBoolean("botao", sim).apply(); }

        @JavascriptInterface
        public boolean ajuste(String qual) {
            if (qual.equals("sobrepor"))
                return abrirTela(new Intent("android.settings.action.MANAGE_OVERLAY_PERMISSION", Uri.parse("package:" + getPackageName())));
            if (qual.equals("atualizar")) { atualizar(); return true; }
            if (qual.equals("musica")) return abrirTela(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            if (qual.equals("leitura")) return abrirTela(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            return abrirTela(new Intent(Settings.ACTION_HOME_SETTINGS));
        }

        private boolean abrirTela(Intent i) {
            try { startActivity(i); return true; }
            catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public String info() {
            try {
                DisplayMetrics m = new DisplayMetrics();
                getWindowManager().getDefaultDisplay().getRealMetrics(m);
                ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
                ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mem);
                JSONObject j = new JSONObject();
                j.put("modelo", Build.MANUFACTURER + " " + Build.MODEL);
                j.put("placa", Build.HARDWARE + " / " + Build.BOARD);
                j.put("android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
                j.put("resolucaoReal", m.widthPixels + " x " + m.heightPixels + " · " + m.densityDpi + " dpi");
                j.put("ramMB", mem.totalMem / 1048576 + " (livre " + mem.availMem / 1048576 + ")");
                return j.toString();
            } catch (Exception e) {
                return "{}";
            }
        }
    }

    private void progresso(final int pct, final String texto) {
        runOnUiThread(new Runnable() {
            public void run() { web.evaluateJavascript("window.baixando && baixando(" + pct + "," + JSONObject.quote(texto) + ")", null); }
        });
    }

    private void avisar(final String texto) {
        runOnUiThread(new Runnable() {
            public void run() { web.evaluateJavascript("window.app && app.toast(" + JSONObject.quote(texto) + ")", null); }
        });
    }

    /** entrega um APK ao instalador do Android, que sempre pede a confirmação na tela */
    private void instalarApk(InputStream e, long total, String soEste, String rotulo) throws IOException {
        PackageInstaller instalador = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        if (soEste != null) p.setAppPackageName(soEste);      // a atualização só troca a própria launcher
        int numero = instalador.createSession(p);
        PackageInstaller.Session sessao = instalador.openSession(numero);
        OutputStream s = sessao.openWrite("apk", 0, -1);
        byte[] bloco = new byte[1 << 16];
        long feito = 0;
        int mostrado = -1;
        for (int n; (n = e.read(bloco)) > 0; ) {
            s.write(bloco, 0, n);
            feito += n;
            int pct = total > 0 ? (int) (feito * 100 / total) : 0;
            if (pct != mostrado) {
                mostrado = pct;
                progresso(pct, rotulo + pct + "%");
            }
        }
        if (total > 0 && feito < total) { sessao.abandon(); throw new IOException("o arquivo veio pela metade"); }
        progresso(100, "Confirme a instalação na tela");
        sessao.fsync(s);
        s.close();
        Intent volta = new Intent(this, MainActivity.class).setAction("instalacao");
        sessao.commit(PendingIntent.getActivity(this, numero, volta, PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
        sessao.close();
        try { Thread.sleep(2500); } catch (InterruptedException x) { /* segue */ }
        progresso(-1, "");
    }

    private static long conferido;
    private static String oferecida = "";

    /** pergunta ao GitHub se há versão mais nova; se houver, baixa sozinho */
    private void conferirVersao() {
        if (android.os.SystemClock.elapsedRealtime() - conferido < 3600000 && conferido != 0) return;
        conferido = android.os.SystemClock.elapsedRealtime();
        new Thread() {
            public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/eumiguelcampos/mee3008/releases/latest").openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(10000);
                    if (c.getResponseCode() != 200) return;
                    java.util.Scanner t = new java.util.Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A");
                    String nova = new JSONObject(t.next()).optString("tag_name").replaceFirst("^v", "");
                    if (!maisNova(nova, getPackageManager().getPackageInfo(getPackageName(), 0).versionName) || nova.equals(oferecida)) return;
                    oferecida = nova;
                    runOnUiThread(new Runnable() { public void run() { atualizar(); } });
                } catch (Exception semRede) {
                    conferido = 0;                  // sem internet: tenta de novo na próxima vez
                }
            }
        }.start();
    }

    private static boolean maisNova(String nova, String atual) {
        String[] a = nova.split("\\."), b = atual.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0, y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    /** busca o APK da última versão publicada; o Android sempre pede a confirmação na tela */
    private void atualizar() {
        progresso(0, "Conectando ao GitHub...");
        new Thread() {
            public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL("https://github.com/eumiguelcampos/mee3008/releases/latest/download/mee3008.apk").openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(60000);
                    if (c.getResponseCode() != 200) throw new IOException("o GitHub respondeu " + c.getResponseCode());
                    instalarApk(c.getInputStream(), c.getContentLength(), getPackageName(), "Baixando a versão nova: ");
                    Thread.sleep(2500);
                    progresso(-1, "");
                } catch (Exception erro) {
                    progresso(-1, "");
                    avisar("Não atualizou: " + erro.getMessage());
                }
            }
        }.start();
    }

    /** botão do carro abre a trip; o botão Início volta ao carro */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if ("instalacao".equals(i.getAction())) {
            int r = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
            if (r == PackageInstaller.STATUS_PENDING_USER_ACTION) startActivity((Intent) i.getParcelableExtra(Intent.EXTRA_INTENT));
            else if (r != PackageInstaller.STATUS_SUCCESS) avisar("Não instalou: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            return;
        }
        String tela = secao(i);
        web.evaluateJavascript("window.app && app.ir('" + tela + "')", null);
    }

    // é a tela inicial: "voltar" não fecha
    @Override
    protected void onActivityResult(int pedido, int resultado, Intent i) {
        if (pedido != 77 || resultado != RESULT_OK || i == null) return;
        java.util.ArrayList<String> ditos = i.getStringArrayListExtra("android.speech.extra.RESULTS");
        if (ditos != null && !ditos.isEmpty())
            web.evaluateJavascript("window.ditado && ditado(" + JSONObject.quote(ditos.get(0)) + ")", null);
    }

    @Override
    public void onBackPressed() { web.evaluateJavascript("window.app && app.ir('inicio')", null); }

    /** versão de teste: se cair, manda o motivo para o computador */
    private void relatarErros() {
        final Thread.UncaughtExceptionHandler antes = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, final Throwable erro) {
                Thread envio = enviarErro(android.util.Log.getStackTraceString(erro));
                try { envio.join(4000); } catch (InterruptedException e) { /* segue */ }
                antes.uncaughtException(t, erro);
            }
        });
    }

    @Override
    public void onWindowFocusChanged(boolean foco) {
        super.onWindowFocusChanged(foco);
        if (foco) {
            web.evaluateJavascript("dispatchEvent(new Event('resize'))", null);
        }
    }

    // em segundo plano o desenho para
    @Override
    protected void onPause() { super.onPause(); web.onPause(); }

    @Override
    protected void onResume() { super.onResume(); web.onResume(); conferirVersao(); }
}
