package br.com.mee.launcher3008;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.SystemClock;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import java.io.InputStream;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;

/**
 * Dados do carro, vindos do app de CAN da própria central. SÓ LEITURA: apenas os códigos de "assinar"
 * são chamados; os que escrevem na caixa CAN nunca.
 */
public class Carro extends Service {
    static final String APP_CAN = "com.nwd.can.setting";
    private static final String SERVICO = "com.nwd.can.sdk.outer.adil.ICanRemote4OuterFeature";
    private static final String RETORNO = "com.nwd.can.sdk.outer.adil.ICanRemoteModelCallback";
    private static final int ASSINAR_PORTA = 11, ASSINAR_CARRO = 17;

    private static final JSONObject ESTADO = new JSONObject();
    /** até quando o pedido de abrir o app de CAN é deixado em paz */
    static volatile long ignorarAte;

    static synchronized void por(String chave, Object valor) {
        try { ESTADO.put(chave, valor == null ? JSONObject.NULL : valor); } catch (Exception e) { /* chave fixa */ }
    }

    static synchronized String json() { return ESTADO.toString(); }

    private ClassLoader doFabricante;
    private ServiceConnection ligacao;
    private BroadcastReceiver receptor;
    private final Handler fila = new Handler();

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        Celular.iniciar(this);
        super.onCreate();
        Notification.Builder n;
        if (Build.VERSION.SDK_INT >= 26) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(
                    new NotificationChannel("carro", "Dados do carro", NotificationManager.IMPORTANCE_MIN));
            n = new Notification.Builder(this, "carro");
        } else n = new Notification.Builder(this);
        startForeground(1, n.setContentTitle("mee 3008").setSmallIcon(android.R.drawable.ic_menu_compass).build());
        try {
            doFabricante = createPackageContext(APP_CAN, Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY).getClassLoader();
        } catch (Exception e) {
            Log.w("MEE3008", "sem o app de CAN: " + e);
        }
        lembrar();
        escutar();
        assinar();
        eu = this;
        fila.postDelayed(repetir, 30000);
    }

    private static Carro eu;
    private int pacotes, tentativas;
    private View cortina;

    /** se nada chegou, assina de novo: a central pode ter subido depois de nós */
    private final Runnable repetir = new Runnable() {
        public void run() {
            if (pacotes > 0 || ++tentativas > 4) return;
            try { if (ligacao != null) unbindService(ligacao); } catch (Exception e) { /* não estava ligado */ }
            assinar();
            fila.postDelayed(this, 30000);
        }
    };

    /** tampa a tela original da central enquanto a nossa não chega; sai sozinha */
    private void cortina(long ms) {
        fila.removeCallbacks(tirarCortina);
        fila.postDelayed(tirarCortina, ms);
        if (cortina != null || (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this))) return;
        try {
            ImageView v = new ImageView(this);
            v.setBackgroundColor(0xff0b0c0e);
            v.setScaleType(ImageView.ScaleType.CENTER);
            InputStream logo = getAssets().open("fotos/emblema-3008.png");
            v.setImageBitmap(BitmapFactory.decodeStream(logo));
            logo.close();
            int tipo = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
            ((WindowManager) getSystemService(WINDOW_SERVICE)).addView(v, new WindowManager.LayoutParams(-1, -1, tipo,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE));
            cortina = v;
        } catch (Exception e) {
            por("erroCortina", e.toString());
        }
    }

    private final Runnable tirarCortina = new Runnable() {
        public void run() {
            if (cortina == null) return;
            try { ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(cortina); } catch (Exception e) { /* já saiu */ }
            cortina = null;
        }
    };

    @Override
    public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }

    private void escutar() {
        receptor = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                String a = String.valueOf(i.getAction());
                try {
                    if (a.equals("com.nwd.ACTION_ILL_STATE_CHANGE")) por("iluminacao", i.getExtras().get("extra_ill_state").toString().equals("1"));
                    else if (a.startsWith("com.bt.ACTION_BT_")) chamada(a.substring("com.bt.ACTION_BT_".length()), i);
                    else if (a.equals("com.nwd.action.ACTION_START_ACTIVITY")) {
                        // botão Home: a central abre a tela dela pelo nome, sem olhar o launcher padrão do Android
                        String pacote = i.getStringExtra("extra_package_name");
                        if ("com.android.launchertheme".equals(pacote) || "com.android.launcher".equals(pacote)) botaoHome();
                    } else if (a.equals("com.nwd.android.ACTION_STATUSBAR_STRING")) {
                        por("barra", i.getStringExtra("extra_string"));
                        temperatura(i.getStringExtra("extra_string"));      // o mesmo texto da barra da central
                    } else if (a.equals("com.nwd.action.send_media_play_time")) {
                        // rádio/música da central: tempo tocado ("meida_duration", sic) e total, em ms
                        Object pos = i.getExtras().get("extra_meida_duration"), total = i.getExtras().get("extra_media_total_time");
                        if (pos instanceof Number) por("centralPos", pos);
                        if (total instanceof Number) por("centralDur", total);
                    } else if (a.equals("com.nwd.action.send_media_play_info")) {
                        // rádio, música local e Bluetooth da central não usam o padrão do Android
                        String nome = i.getStringExtra("extra_media_name");
                        por("centralTitulo", nome);
                        por("centralArtista", nome == null ? null : i.getStringExtra("extra_media_artist"));
                    } else if (APP_CAN.equals(i.getStringExtra("extra_package_name"))) botaoDoCarro();
                } catch (Exception e) {
                    Log.w("MEE3008", a + ": " + e);
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction("com.nwd.ACTION_ILL_STATE_CHANGE");
        f.addAction("com.nwd.action.send_media_play_time");
        f.addAction("com.nwd.action.ACTION_START_NWD_ACTIVITY");
        f.addAction("com.nwd.action.send_media_play_info");
        f.addAction("com.nwd.android.ACTION_STATUSBAR_STRING");
        f.addAction("com.nwd.action.ACTION_START_ACTIVITY");
        for (String q : new String[] { "INCOMING_CALL", "INCOMING_NUMBER", "OUTGOING_CALL", "OUTGOING_NUMBER", "END_CALL",
                "HFP_RELEASE", "CALLLOG_CHANGE" }) f.addAction("com.bt.ACTION_BT_" + q);
        registerReceiver(receptor, f);
    }

    /** quem liga ou para quem se ligou, pelos avisos do Bluetooth da central. Atender continua na tela dela. */
    private void chamada(String qual, Intent i) throws Exception {
        String numero = i.getStringExtra("extra_phone_number"), nome = i.getStringExtra("extra_phone_name");
        if (qual.equals("END_CALL") || qual.equals("HFP_RELEASE")) { por("chamada", null); return; }
        if (qual.equals("CALLLOG_CHANGE")) { lembrarChamada(nome, numero); return; }
        JSONObject c;
        synchronized (Carro.class) { c = ESTADO.optJSONObject("chamada"); }
        c = c == null ? new JSONObject() : new JSONObject(c.toString());
        c.put("saindo", qual.startsWith("OUTGOING"));
        if (numero != null && numero.length() > 0) c.put("numero", numero);
        if (nome != null && nome.length() > 0) c.put("nome", nome);
        por("chamada", c);
    }

    /** recentes só ficam guardadas se o dono ligar, e nunca saem da central */
    private void lembrarChamada(String nome, String numero) throws Exception {
        android.content.SharedPreferences g = getSharedPreferences("mee", 0);
        if (!g.getBoolean("recentes", false) || (nome == null && numero == null)) return;
        JSONArray antes = new JSONArray(g.getString("chamadas", "[]")), depois = new JSONArray();
        depois.put(new JSONObject().put("nome", nome == null ? "" : nome).put("numero", numero == null ? "" : numero)
                .put("quando", System.currentTimeMillis()));
        for (int n = 0; n < antes.length() && depois.length() < 8; n++) depois.put(antes.get(n));
        g.edit().putString("chamadas", depois.toString()).apply();
    }

    /** o botão do computador de bordo pede o app de CAN: lemos a trip e voltamos para a nossa tela */
    private void botaoDoCarro() {
        if (!getSharedPreferences("mee", 0).getBoolean("botao", true) || SystemClock.elapsedRealtime() < ignorarAte) return;
        if (Leitura.ativa != null) Leitura.ativa.coletar();
        // cada toque reabre o app de CAN: a volta conta a partir do ÚLTIMO toque
        long espera = Leitura.ativa != null ? 2800 : 250;
        cortina(espera + 800);
        fila.removeCallbacks(cobrir);
        fila.postDelayed(cobrir, espera);
    }

    private final Runnable cobrir = new Runnable() { public void run() { voltar(Carro.this); } };

    /** duas vezes: a tela da central demora a subir e não pode ficar por cima */
    private void botaoHome() {
        if (!getSharedPreferences("mee", 0).getBoolean("home", true)) return;
        fila.removeCallbacks(cobrir);
        fila.removeCallbacks(inicio);
        cortina(2000);
        for (int ms : new int[] { 120, 600, 1400 }) fila.postDelayed(inicio, ms);
    }

    private final Runnable inicio = new Runnable() { public void run() { voltar(Carro.this, "inicio"); } };

    static void voltar(Context c) { voltar(c, "trip"); }

    static void voltar(Context c, String tela) {
        if (eu != null && eu.cortina != null && "trip".equals(tela)) {     // a leitura acabou: a cortina pode sair
            eu.fila.removeCallbacks(eu.tirarCortina);
            eu.fila.postDelayed(eu.tirarCortina, 700);
        }
        try {
            c.startActivity(new Intent(c, MainActivity.class).putExtra("tela", tela)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Exception e) {
            Log.w("MEE3008", "não voltei: " + e);
        }
    }

    private void assinar() {
        ligacao = new ServiceConnection() {
            public void onServiceConnected(ComponentName n, IBinder servico) {
                pedir(servico, ASSINAR_PORTA);
                pedir(servico, ASSINAR_CARRO);
                por("conectado", true);
            }
            public void onServiceDisconnected(ComponentName n) { por("conectado", false); }
        };
        try {
            bindService(new Intent().setComponent(new ComponentName(APP_CAN, "com.nwd.can.service.CanService")), ligacao, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            Log.w("MEE3008", "serviço da CAN fechado: " + e);
        }
    }

    private void pedir(IBinder servico, int codigo) {
        Parcel pedido = Parcel.obtain(), resposta = Parcel.obtain();
        try {
            pedido.writeInterfaceToken(SERVICO);
            pedido.writeStrongBinder(retorno());
            servico.transact(codigo, pedido, resposta, 0);      // a central sempre responde "false"
            resposta.readException();
        } catch (Exception e) {
            Log.w("MEE3008", "assinatura " + codigo + ": " + e);
        } finally {
            pedido.recycle();
            resposta.recycle();
        }
    }

    private IBinder retorno() {
        return new Binder() {
            @Override
            protected boolean onTransact(int codigo, Parcel dados, Parcel resposta, int flags) {
                if (codigo != 1 && codigo != 2) return false;
                try {
                    dados.enforceInterface(RETORNO);
                    if (codigo == 1) portas(dados.createByteArray());
                    else if (dados.readInt() != 0) carro(dados);
                } catch (Throwable e) {
                    por("erroCarro", e.toString());
                    Log.w("MEE3008", "pacote: " + e);
                }
                if (resposta != null) resposta.writeNoException();
                return true;
            }
        };
    }

    /** 6E 03 01 XX: 80 motorista, 40 passageiro, 20 traseira esquerda, 10 traseira direita (confirmado no carro) */
    private static void portas(byte[] b) throws Exception {
        if (b == null || b.length < 4 || b[0] != 0x6E || b[1] != 0x03) return;
        int x = b[3];
        por("portas", new JSONObject().put("portaDE", (x & 0x80) != 0).put("portaDD", (x & 0x40) != 0)
                .put("portaTE", (x & 0x20) != 0).put("portaTD", (x & 0x10) != 0));
    }

    private void carro(Parcel dados) throws Exception {
        Class<?> classe = doFabricante.loadClass("com.nwd.can.sdk.data.CarInfo");
        Parcelable.Creator<?> criador = (Parcelable.Creator<?>) classe.getField("CREATOR").get(null);
        Object info = criador.createFromParcel(dados);
        por("pacotesCarro", ++pacotes);
        por("outtemp", String.valueOf(campo(info, "mstrOuttemp")));
        Object vel = campo(info, "mInstantanSpeed"), farois = campo(info, "mBigLamps");
        Object temp = campo(info, "mstrOuttemp"), total = campo(info, "mDrivingMile");
        if (vel instanceof Number && ((Number) vel).intValue() >= 0) por("vel", vel);
        if (farois instanceof Number) por("farois", ((Number) farois).intValue() == 1);
        if (temp != null) temperatura(temp.toString());
        if (total instanceof Number && ((Number) total).intValue() > 0) {
            por("odometro", total);
            getSharedPreferences("mee", 0).edit().putInt("odometro", ((Number) total).intValue()).apply();
        }
    }

    /** "28℃", "28 °C", "-3.5℃"; outro texto ou Fahrenheit não entra */
    private void temperatura(String texto) {
        if (texto == null || !texto.matches("\\s*-?\\d+(\\.\\d+)?\\s*(℃|°C)\\s*")) return;
        float t = Float.parseFloat(texto.replaceAll("[^0-9.-]", ""));
        if (t <= -40) return;      // -40 é "sem sensor"
        por("temp", (double) t);
        getSharedPreferences("mee", 0).edit().putFloat("temp", t).putLong("tempQuando", System.currentTimeMillis()).apply();
    }

    /** a central só manda esses dados quando algo muda no carro: começa com o último conhecido */
    private void lembrar() {
        android.content.SharedPreferences g = getSharedPreferences("mee", 0);
        if (System.currentTimeMillis() - g.getLong("tempQuando", 0) < 30 * 60000) por("temp", (double) g.getFloat("temp", 0));
        if (g.contains("odometro")) por("odometro", g.getInt("odometro", 0));
    }

    private static Object campo(Object o, String nome) {
        try {
            Field f = o.getClass().getDeclaredField(nome);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            return null;
        }
    }
}
