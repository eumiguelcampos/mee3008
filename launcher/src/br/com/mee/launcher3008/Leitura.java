package br.com.mee.launcher3008;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONObject;

import java.util.List;

/**
 * A trip não sai do app de CAN por outro caminho: lemos o que ele mostra. Os únicos toques são nas
 * abas Trip A e Trip B dele, e só quando pedimos a leitura.
 */
public class Leitura extends AccessibilityService {
    static volatile Leitura ativa;
    private static final String ID = Carro.APP_CAN + ":id/";
    private final Handler fila = new Handler();
    private JSONObject lido = new JSONObject();
    private boolean coletando;

    @Override
    protected void onServiceConnected() { ativa = this; }

    @Override
    public boolean onUnbind(android.content.Intent i) { ativa = null; return false; }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        // quem está nos ajustes do app de CAN não pode ser puxado de volta
        if (String.valueOf(e.getClassName()).endsWith("FragmentActivity"))
            Carro.ignorarAte = SystemClock.elapsedRealtime() + 60000;
        if (!coletando) ler();
    }

    @Override
    public void onInterrupt() { }

    /** Ecu (autonomia) → Trip A → Trip B → volta para a nossa tela */
    void coletar() {
        if (coletando) return;
        coletando = true;
        esperar(0);
    }

    private void esperar(final int vezes) {
        fila.postDelayed(new Runnable() {
            public void run() {
                if (achar("radio2") == null) {
                    if (vezes < 20) esperar(vezes + 1); else terminar();
                    return;
                }
                tocar("radio1");
                depois(400, new Runnable() { public void run() {
                    ler(); tocar("radio2");
                    depois(500, new Runnable() { public void run() {
                        ler(); tocar("radio3");
                        depois(500, new Runnable() { public void run() { ler(); terminar(); } });
                    } });
                } });
            }
        }, 250);
    }

    private void depois(int ms, Runnable r) { fila.postDelayed(r, ms); }

    private void terminar() {
        coletando = false;
        Carro.voltar(this);
    }

    private AccessibilityNodeInfo achar(String id) {
        AccessibilityNodeInfo raiz = getRootInActiveWindow();
        if (raiz == null || !Carro.APP_CAN.contentEquals(String.valueOf(raiz.getPackageName()))) return null;
        List<AccessibilityNodeInfo> l = raiz.findAccessibilityNodeInfosByViewId(ID + id);
        return l.isEmpty() ? null : l.get(0);
    }

    private void tocar(String id) {
        AccessibilityNodeInfo n = achar(id);
        if (n != null) n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private void ler() {
        boolean novo = false;
        novo |= numero("tv_CanDriverMileage", "autonomia");
        for (String t : new String[] { "A", "B" }) {
            novo |= numero("tv_Trip" + t + "_AverageOilConsumption", "consumo" + t);
            novo |= numero("tv_Trip" + t + "_DriverMileage", "trip" + t);
            novo |= numero("tv_Trip" + t + "_AverageSpeed", "vel" + t);
        }
        if (!novo) return;
        try { lido.put("quando", System.currentTimeMillis()); } catch (Exception e) { /* chave fixa */ }
        getSharedPreferences("mee", 0).edit().putString("trip", lido.toString()).apply();
    }

    private boolean numero(String id, String chave) {
        AccessibilityNodeInfo n = achar(id);
        if (n == null || n.getText() == null) return false;
        String[] partes = n.getText().toString().trim().split(" ");
        try {
            if (lido.length() == 0) lido = new JSONObject(getSharedPreferences("mee", 0).getString("trip", "{}"));
            lido.put(chave, Double.parseDouble(partes[0].replace(',', '.')));
            return true;
        } catch (Exception e) {
            return false;                    // "--": mantém a última leitura
        }
    }
}
