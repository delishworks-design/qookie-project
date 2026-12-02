package com.kapetid.pos;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Base64;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

@CapacitorPlugin(name = "KapetidPrinter")
public class KapetidPrinterPlugin extends Plugin {
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothSocket socket;
    private OutputStream out;
    private String connectedAddress;
    private PluginCall pendingPickCall;

    private final ActivityResultLauncher<String> permissionLauncher =
            getActivity().registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (pendingPickCall != null) {
                    PluginCall call = pendingPickCall;
                    pendingPickCall = null;
                    if (granted) showDevicePicker(call);
                    else call.reject("Bluetooth permission denied");
                }
            });

    @PluginMethod
    public void pickAndConnect(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(getContext(), Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                pendingPickCall = call;
                permissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT);
                return;
            }
        }
        showDevicePicker(call);
    }

    private void showDevicePicker(PluginCall call) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) { call.reject("Bluetooth not supported"); return; }
        if (!adapter.isEnabled()) { call.reject("Bluetooth is off"); return; }
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded == null || bonded.isEmpty()) { call.reject("No paired Bluetooth devices. Pair POS-5990U in Android Bluetooth settings first."); return; }
        ArrayList<BluetoothDevice> devices = new ArrayList<>(bonded);
        String[] names = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            BluetoothDevice d = devices.get(i);
            String name = d.getName() != null ? d.getName() : "Unknown";
            names[i] = name + " (" + d.getAddress() + ")";
        }
        getActivity().runOnUiThread(() -> {
            android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(getActivity());
            b.setTitle("Select printer");
            b.setItems(names, (dialog, which) -> connectTo(devices.get(which), call));
            b.setNegativeButton("Cancel", (dialog, which) -> call.reject("Cancelled"));
            b.show();
        });
    }

    private void connectTo(BluetoothDevice device, PluginCall call) {
        try {
            close();
            BluetoothSocket s = device.createRfcommSocketToServiceRecord(SPP_UUID);
            BluetoothAdapter.getDefaultAdapter().cancelDiscovery();
            s.connect();
            socket = s;
            out = s.getOutputStream();
            connectedAddress = device.getAddress();
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("message", "Connected to " + (device.getName() != null ? device.getName() : device.getAddress()));
            ret.put("address", device.getAddress());
            call.resolve(ret);
        } catch (Exception e) {
            close();
            call.reject("Connect failed: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void printBase64(PluginCall call) {
        String data = call.getString("data");
        if (data == null || data.isEmpty()) { call.reject("Missing data"); return; }
        try {
            if (socket == null || out == null) {
                call.reject("Printer not connected. Use Connect paired SPP printer first.");
                return;
            }
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            out.write(bytes);
            out.flush();
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
        } catch (Exception e) {
            close();
            call.reject("Print failed: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void disconnect(PluginCall call) {
        close();
        JSObject ret = new JSObject(); ret.put("ok", true); call.resolve(ret);
    }

    private void close() {
        try { if (out != null) out.close(); } catch (Exception ignored) {}
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
        out = null; socket = null; connectedAddress = null;
    }
}
