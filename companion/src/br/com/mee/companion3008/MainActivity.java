package br.com.mee.companion3008;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Uma tela só, que muda conforme o momento: liberar, permitir o carro, conectado. */
public class MainActivity extends Activity {
    private static final int ESCOLHER = 2;
    private final Handler fila = new Handler();
    private final List<Uri> espera = new ArrayList<>();
    private TextView titulo, texto, principal, secundario, envio;
    private boolean enviando;

    private final Runnable pintar = new Runnable() {
        @Override public void run() {
            pintar();
            fila.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        LinearLayout tela = new LinearLayout(this);
        tela.setOrientation(LinearLayout.VERTICAL);
        tela.setGravity(Gravity.CENTER_HORIZONTAL);
        tela.setPadding(dp(28), dp(36), dp(28), dp(28));
        imagem(tela, R.drawable.mee, 190, 0);
        imagem(tela, R.drawable.emblema, 140, 18);
        View risco = new View(this);
        risco.setBackgroundColor(0xffff4a22);
        LinearLayout.LayoutParams r = new LinearLayout.LayoutParams(dp(60), dp(3));
        r.setMargins(0, dp(20), 0, dp(28));
        tela.addView(risco, r);
        titulo = texto(tela, 23, 0xffffffff, 10);
        texto = texto(tela, 16, 0xffc9cbd0, 30);
        principal = botao(tela, 0xffc81d0c);
        secundario = botao(tela, 0xff23252a);
        envio = texto(tela, 15, 0xffffb4a4, 0);

        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(0xff0b0c0e);
        rolagem.setFillViewport(true);
        rolagem.addView(tela);
        setContentView(rolagem);

        List<String> pedir = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) pedir.add("android.permission.BLUETOOTH_CONNECT");
        if (Build.VERSION.SDK_INT >= 33) pedir.add("android.permission.POST_NOTIFICATIONS");
        if (!pedir.isEmpty()) requestPermissions(pedir.toArray(new String[0]), 1);
        receber(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        receber(i);
    }

    @Override protected void onResume() { super.onResume(); pintar.run(); }

    @Override protected void onPause() { fila.removeCallbacks(pintar); super.onPause(); }

    @Override public void onRequestPermissionsResult(int pedido, String[] quais, int[] respostas) {
        NotificacoesService.atualizar();                 // com o Bluetooth liberado, passa a escutar nele
    }

    private boolean liberado() {
        String quem = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return quem != null && quem.contains(getPackageName() + "/");
    }

    private void pintar() {
        final JSONObject central = NotificacoesService.central;
        if (!liberado()) {
            mostrar("Falta um passo", "Libere o acesso às notificações para as mensagens chegarem ao carro.");
            acao(principal, "Liberar notificações", new Runnable() { @Override public void run() {
                startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            } });
            acao(secundario, null, null);
        } else if (Ligacao.pendenteChave != null) {
            mostrar("Carro encontrado", Ligacao.pendenteNome + " quer se conectar a este celular.");
            acao(principal, "Permitir", new Runnable() { @Override public void run() {
                Ligacao.permitir(getSharedPreferences("companion", MODE_PRIVATE), true);
                pintar();
            } });
            acao(secundario, "Agora não", new Runnable() { @Override public void run() {
                Ligacao.permitir(getSharedPreferences("companion", MODE_PRIVATE), false);
                pintar();
            } });
        } else if (central != null) {
            mostrar("Conectado ao 3008", "Por " + central.optString("via") + ". As mensagens aparecem no carro.");
            acao(principal, "Enviar arquivo", new Runnable() { @Override public void run() {
                startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*")
                        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), ESCOLHER);
            } });
            acao(secundario, null, null);
            if (!espera.isEmpty() && !enviando) enviar(central);
        } else {
            mostrar("Procurando o carro", "Ligue a central e pareie o Bluetooth, ou conecte-a no hotspot deste celular.");
            acao(principal, null, null);
            acao(secundario, "Economia de bateria", new Runnable() { @Override public void run() {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } });
        }
    }

    // ---------- arquivos ----------
    @SuppressWarnings("deprecation")
    private void receber(Intent i) {
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) espera.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            ArrayList<Uri> u = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (u != null) espera.addAll(u);
        }
        if (!espera.isEmpty()) envio.setText(espera.size() + " arquivo(s) esperando o carro");
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent i) {
        if (pedido != ESCOLHER || resultado != RESULT_OK || i == null) return;
        ClipData varios = i.getClipData();
        if (varios != null) for (int n = 0; n < varios.getItemCount(); n++) espera.add(varios.getItemAt(n).getUri());
        else if (i.getData() != null) espera.add(i.getData());
    }

    private void enviar(final JSONObject central) {
        enviando = true;
        final List<Uri> agora = new ArrayList<>(espera);
        espera.clear();
        new Thread() {
            @Override public void run() {
                int feitos = 0;
                String falha = null;
                for (Uri u : agora) {
                    try {
                        mandar(central, u);
                        feitos++;
                    } catch (Exception e) {
                        falha = "Não enviou. Deixe o carro e o celular na mesma rede (hotspot).";
                        break;
                    }
                }
                final String fim = falha != null ? falha : feitos + " arquivo(s) no carro, na pasta Download";
                runOnUiThread(new Runnable() { @Override public void run() { envio.setText(fim); enviando = false; } });
            }
        }.start();
    }

    private void mandar(JSONObject central, Uri u) throws Exception {
        String nome = "arquivo";
        try (Cursor c = getContentResolver().query(u, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) nome = c.getString(0);
        }
        long tamanho = 0;
        byte[] bloco = new byte[1 << 16];
        try (InputStream e = getContentResolver().openInputStream(u)) {      // conta antes: o carro exige o tamanho
            for (int n; (n = e.read(bloco)) > 0; ) tamanho += n;
        }
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + central.getString("ip") + ":" + central.getInt("porta")
                + "/enviar?n=" + URLEncoder.encode(nome, "UTF-8").replace("+", "%20")).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(30000);
        c.setRequestMethod("POST");
        c.setRequestProperty("X-Senha", central.getString("senha"));
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(tamanho);
        final String rotulo = nome;
        long feito = 0;
        try (InputStream e = getContentResolver().openInputStream(u); OutputStream s = c.getOutputStream()) {
            for (int n; (n = e.read(bloco)) > 0; ) {
                s.write(bloco, 0, n);
                feito += n;
                final long pct = tamanho > 0 ? feito * 100 / tamanho : 100;
                runOnUiThread(new Runnable() { @Override public void run() { envio.setText(rotulo + ": " + pct + "%"); } });
            }
        }
        if (c.getResponseCode() != 200) throw new java.io.IOException("o carro respondeu " + c.getResponseCode());
    }

    // ---------- desenho ----------
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void imagem(LinearLayout tela, int qual, int largura, int acima) {
        ImageView v = new ImageView(this);
        v.setImageResource(qual);
        v.setAdjustViewBounds(true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(largura), -2);
        p.topMargin = dp(acima);
        tela.addView(v, p);
    }

    private TextView texto(LinearLayout tela, int tamanho, int cor, int abaixo) {
        TextView t = new TextView(this);
        t.setTextSize(tamanho);
        t.setTextColor(cor);
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(abaixo);
        tela.addView(t, p);
        return t;
    }

    private TextView botao(LinearLayout tela, int cor) {
        TextView b = texto(tela, 18, 0xffffffff, 12);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(cor);
        fundo.setCornerRadius(dp(14));
        b.setBackground(fundo);
        b.setPadding(dp(16), dp(17), dp(16), dp(17));
        return b;
    }

    private void mostrar(String t, String d) {
        titulo.setText(t);
        texto.setText(d);
    }

    private void acao(TextView b, String rotulo, final Runnable faz) {
        b.setVisibility(rotulo == null ? View.GONE : View.VISIBLE);
        if (rotulo == null) return;
        b.setText(rotulo);
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { faz.run(); } });
    }
}
