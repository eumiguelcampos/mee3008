package br.com.mee.companion3008;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Transporte: uma linha JSON por evento, por Bluetooth (RFCOMM) ou TCP local.
 *
 * central -> celular: {"tipo":"ola","versao":2,"chave","nome","ip","porta","senha"}
 * celular -> central: {"tipo":"aguarde"} até o usuário permitir; depois {"tipo":"ola","versao":2}
 * Uma central nova só entra quando o usuário toca em Permitir; a chave dela fica guardada.
 */
class Ligacao {
    static final int VERSAO = 2, PORTA = 8377;
    static final UUID SERVICO = UUID.fromString("7b3f1c9a-3008-4d2e-9a51-6c2a5d0e3008");
    private static final int LINHA_MAXIMA = 4096, PING = 10, SILENCIO = 30000;

    interface Ouvinte {
        void conectou(JSONObject central);
        void recebeu(JSONObject pedido);
        void caiu();
        void pediu(String nome);
    }

    /** central esperando o toque em Permitir */
    static volatile String pendenteChave, pendenteNome;

    private final SharedPreferences prefs;
    private final Ouvinte ouvinte;
    private final ExecutorService escrita = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService relogio = Executors.newSingleThreadScheduledExecutor();
    private BluetoothServerSocket servidorBt;
    private ServerSocket servidorTcp;
    private volatile Closeable cliente;
    private volatile OutputStream saida;
    private volatile long ultimaLinha;
    private volatile boolean parada;

    Ligacao(SharedPreferences prefs, Ouvinte ouvinte) {
        this.prefs = prefs;
        this.ouvinte = ouvinte;
    }

    boolean conectada() { return saida != null; }

    static void permitir(SharedPreferences p, boolean sim) {
        String chave = pendenteChave;
        if (chave == null) return;
        if (sim) {
            Set<String> todas = new HashSet<>(p.getStringSet("centrais", new HashSet<String>()));
            todas.add(chave);
            p.edit().putStringSet("centrais", todas).apply();
        }
        pendenteChave = null;
    }

    synchronized void iniciar() {
        abrirBluetooth();
        abrirRede();
        relogio.scheduleWithFixedDelay(new Runnable() { @Override public void run() {
            if (saida == null) return;
            // fora da fila de escrita: uma escrita presa não pode impedir a queda
            if (System.currentTimeMillis() - ultimaLinha > SILENCIO) fechar(cliente);
            else try { mandar(new JSONObject().put("tipo", "ping")); } catch (JSONException impossivel) { }
        } }, PING, PING, TimeUnit.SECONDS);
    }

    synchronized void parar() {
        parada = true;
        pendenteChave = null;
        fechar(servidorBt); fechar(servidorTcp); fechar(cliente);
        cliente = null; saida = null;
        relogio.shutdownNow();
        escrita.shutdown();
    }

    /** sem central conectada, o evento é descartado: nada fica guardado para depois */
    void mandar(final JSONObject o) {
        final OutputStream para = saida;
        if (para == null || parada) return;
        escrita.execute(new Runnable() { @Override public void run() {
            try {
                para.write((o.toString() + "\n").getBytes("UTF-8"));
                para.flush();
            } catch (IOException perdeu) { fechar(cliente); }
        } });
    }

    private void abrirBluetooth() {
        try {
            BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
            if (bt == null || !bt.isEnabled()) return;
            final BluetoothServerSocket s = bt.listenUsingRfcommWithServiceRecord("mee 3008", SERVICO);
            servidorBt = s;
            new Thread(new Runnable() { @Override public void run() {
                try {
                    while (!parada) {
                        BluetoothSocket c = s.accept();           // só aparelhos pareados
                        atender(c, c.getInputStream(), c.getOutputStream(), "Bluetooth", null);
                    }
                } catch (IOException fim) { /* servidor fechado */ }
            } }).start();
        } catch (IOException | SecurityException semBt) { /* segue só com Wi-Fi */ }
    }

    private void abrirRede() {
        try {
            final ServerSocket s = new ServerSocket(PORTA);
            servidorTcp = s;
            new Thread(new Runnable() { @Override public void run() {
                try {
                    while (!parada) {
                        Socket c = s.accept();
                        if (!c.getInetAddress().isSiteLocalAddress() && !c.getInetAddress().isLoopbackAddress()) {
                            c.close();
                            continue;
                        }
                        atender(c, c.getInputStream(), c.getOutputStream(), "Wi-Fi", c.getInetAddress().getHostAddress());
                    }
                } catch (IOException fim) { /* servidor fechado */ }
            } }).start();
        } catch (IOException ocupada) { /* segue só com Bluetooth */ }
    }

    private void atender(final Closeable conexao, final InputStream entrada, final OutputStream retorno,
                         final String via, final String ip) {
        if (parada) { fechar(conexao); return; }
        new Thread(new Runnable() { @Override public void run() {
            try {
                JSONObject ola = new JSONObject(linha(entrada));
                String chave = ola.getString("chave");
                if (chave.length() < 16) return;
                if (!autorizada(chave)) {
                    if (pendenteChave != null) return;             // um pedido por vez
                    pendenteNome = ola.optString("nome", "Carro");
                    pendenteChave = chave;
                    ouvinte.pediu(pendenteNome);
                    for (int i = 0; i < 40 && !parada && chave.equals(pendenteChave); i++) {
                        retorno.write("{\"tipo\":\"aguarde\"}\n".getBytes("UTF-8"));
                        retorno.flush();
                        Thread.sleep(3000);
                    }
                    if (chave.equals(pendenteChave)) pendenteChave = null;
                    if (!autorizada(chave)) return;
                }
                synchronized (Ligacao.this) {
                    if (parada) return;
                    fechar(cliente);                              // uma central por vez
                    cliente = conexao;
                    ultimaLinha = System.currentTimeMillis();
                    saida = retorno;
                }
                mandar(new JSONObject().put("tipo", "ola").put("versao", VERSAO));
                ola.put("via", via);
                if (ip != null) ola.put("ip", ip);                 // pela rede, vale o endereço de onde veio
                ouvinte.conectou(ola);
                while (true) {
                    String texto = linha(entrada);
                    ultimaLinha = System.currentTimeMillis();
                    JSONObject o = new JSONObject(texto);
                    if (!"pong".equals(o.optString("tipo"))) ouvinte.recebeu(o);
                }
            } catch (Exception fim) {
                /* ligação encerrada */
            } finally {
                fechar(conexao);
                boolean eraAtual;
                synchronized (Ligacao.this) {
                    eraAtual = cliente == conexao;
                    if (eraAtual) { cliente = null; saida = null; }
                }
                if (eraAtual && !parada) ouvinte.caiu();
            }
        } }).start();
    }

    private boolean autorizada(String chave) {
        return prefs.getStringSet("centrais", new HashSet<String>()).contains(chave);
    }

    private static String linha(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != '\n') {
            if (c < 0 || b.size() >= LINHA_MAXIMA) throw new IOException("fim");
            b.write(c);
        }
        return b.toString("UTF-8");
    }

    private static void fechar(Closeable c) {
        if (c != null) try { c.close(); } catch (IOException ignorado) { }
    }
}
