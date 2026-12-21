package br.com.mee.companion3008;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Uma tela só: código, permissões, carro e o liga/desliga. */
public class MainActivity extends Activity {
    private SharedPreferences p;
    private Button carro;

    @Override protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        p = getSharedPreferences("companion", MODE_PRIVATE);
        if (!p.contains("codigo")) {
            p.edit().putString("codigo", String.format(Locale.US, "%06d", new SecureRandom().nextInt(1000000))).apply();
        }
        LinearLayout tela = new LinearLayout(this);
        tela.setOrientation(LinearLayout.VERTICAL);
        int m = (int) (24 * getResources().getDisplayMetrics().density);
        tela.setPadding(m, m, m, m);

        TextView codigo = new TextView(this);
        codigo.setText("Código da central: " + p.getString("codigo", ""));
        codigo.setTextSize(22);
        tela.addView(codigo);

        botao(tela, "Permitir notificações", new Runnable() { @Override public void run() {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } });
        carro = botao(tela, "", new Runnable() { @Override public void run() { escolherCarro(); } });
        mostrarCarro();
        botao(tela, "Economia de bateria", new Runnable() { @Override public void run() {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } });

        Switch ligado = new Switch(this);                        // começa desligado
        ligado.setText("Enviar mensagens para o carro");
        ligado.setTextSize(18);
        ligado.setChecked(p.getBoolean("ligado", false));
        ligado.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean marcado) {
                p.edit().putBoolean("ligado", marcado).apply();
                NotificacoesService.atualizar();
            }
        });
        tela.addView(ligado);
        setContentView(tela);

        List<String> pedir = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) pedir.add("android.permission.BLUETOOTH_CONNECT");
        if (Build.VERSION.SDK_INT >= 33) pedir.add("android.permission.POST_NOTIFICATIONS");
        if (!pedir.isEmpty()) requestPermissions(pedir.toArray(new String[0]), 1);
    }

    private Button botao(LinearLayout tela, String texto, final Runnable acao) {
        Button b = new Button(this);
        b.setText(texto);
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { acao.run(); } });
        tela.addView(b);
        return b;
    }

    private void mostrarCarro() {
        carro.setText("Carro: " + p.getString("carroNome", "qualquer um"));
    }

    /** com um carro escolhido, o app só escuta quando o Bluetooth dele conectar */
    private void escolherCarro() {
        final List<String> nomes = new ArrayList<>(), enderecos = new ArrayList<>();
        nomes.add("qualquer um");
        enderecos.add("");
        try {
            BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
            if (bt != null) for (BluetoothDevice d : bt.getBondedDevices()) {
                nomes.add(d.getName() == null ? d.getAddress() : d.getName());
                enderecos.add(d.getAddress());
            }
        } catch (SecurityException semPermissao) { /* só "qualquer um" */ }
        new AlertDialog.Builder(this).setTitle("Carro")
                .setItems(nomes.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        p.edit().putString("carro", enderecos.get(i)).putString("carroNome", nomes.get(i)).apply();
                        mostrarCarro();
                        NotificacoesService.atualizar();
                    }
                }).show();
    }

    @Override public void onRequestPermissionsResult(int pedido, String[] quais, int[] respostas) {
        NotificacoesService.atualizar();
    }
}
