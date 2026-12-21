package br.com.mee.companion3008;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Transporte: uma linha JSON por evento, por Bluetooth (RFCOMM) ou TCP local. Não sabe nada de mensagens.
 *
 * central -> celular: {"tipo":"ola","versao":1,"codigo":"123456"}, depois o que a central pedir
 * celular -> central: {"tipo":"ola","versao":1}, {"tipo":"ping"} a cada 10 s e os eventos
 * A central responde {"tipo":"pong"} a cada ping; 30 s sem nada derruba a ligação.
 */
class Ligacao {
    static final int VERSAO = 1, PORTA = 8377;
    static final UUID SERVICO = UUID.fromString("7b3f1c9a-3008-4d2e-9a51-6c2a5d0e3008");
    private static final int LINHA_MAXIMA = 4096, PRAZO_OLA = 10, PING = 10, SILENCIO = 30000;

    interface Ouvinte {
        void conectou();
        void recebeu(JSONObject pedido);
        void caiu();
    }

    private final String codigo;
    private final Ouvinte ouvinte;
    private final ExecutorService escrita = Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService relogio = Executors.newSingleThreadScheduledExecutor();
    private BluetoothServerSocket servidorBt;
    private ServerSocket servidorTcp;
    private volatile Closeable cliente;
    private volatile OutputStream saida;
    private volatile long ultimaLinha;
    private volatile int erros;
    private volatile boolean parada;

    Ligacao(String codigo, Ouvinte ouvinte) {
        this.codigo = codigo;
        this.ouvinte = ouvinte;
    }

    boolean conectada() { return saida != null; }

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
                    while (erros < 10) {
                        BluetoothSocket c = s.accept();           // só aparelhos pareados
                        atender(c, c.getInputStream(), c.getOutputStream());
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
                    while (erros < 10) {                          // trava tentativas de adivinhar o código
                        Socket c = s.accept();
                        if (!c.getInetAddress().isSiteLocalAddress()) { c.close(); continue; }
                        atender(c, c.getInputStream(), c.getOutputStream());
                    }
                    s.close();
                } catch (IOException fim) { /* servidor fechado */ }
            } }).start();
        } catch (IOException ocupada) { /* segue só com Bluetooth */ }
    }

    private void atender(final Closeable conexao, final InputStream entrada, final OutputStream retorno) {
        if (parada) { fechar(conexao); return; }
        final boolean[] autorizado = { false };
        // Bluetooth não tem tempo limite próprio: quem não se apresentar é desligado
        relogio.schedule(new Runnable() { @Override public void run() {
            if (!autorizado[0]) fechar(conexao);
        } }, PRAZO_OLA, TimeUnit.SECONDS);
        new Thread(new Runnable() { @Override public void run() {
            try {
                JSONObject ola = new JSONObject(linha(entrada));
                if (!codigo.equals(ola.optString("codigo"))) {
                    erros++;
                    Thread.sleep(2000);
                    return;
                }
                synchronized (Ligacao.this) {
                    if (parada) return;
                    autorizado[0] = true;
                    erros = 0;
                    fechar(cliente);                              // uma central por vez
                    cliente = conexao;
                    ultimaLinha = System.currentTimeMillis();
                    saida = retorno;
                }
                mandar(new JSONObject().put("tipo", "ola").put("versao", VERSAO));
                ouvinte.conectou();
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
