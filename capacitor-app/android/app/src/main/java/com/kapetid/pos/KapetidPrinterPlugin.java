package com.kapetid.pos;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Base64;

import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

@CapacitorPlugin(
        name = "KapetidPrinter",
        permissions = {
                @Permission(alias = "bluetooth", strings = {
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN
                })
        }
)
public class KapetidPrinterPlugin extends Plugin {
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private BluetoothSocket socket;
    private OutputStream out;
    private String connectedAddress;

    @PluginMethod
    public void pickAndConnect(PluginCall call) {
        requestPermissionThen(call);
    }

    @PluginMethod
    public void connectAddress(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && getPermissionState("bluetooth") != PermissionState.GRANTED) {
            call.reject("Bluetooth permission not granted");
            return;
        }
        continueWith(call);
    }

    private void requestPermissionThen(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && getPermissionState("bluetooth") != PermissionState.GRANTED) {
            requestPermissionForAlias("bluetooth", call, "bluetoothPermissionCallback");
            return;
        }
        continueWith(call);
    }

    @PermissionCallback
    private void bluetoothPermissionCallback(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && getPermissionState("bluetooth") != PermissionState.GRANTED) {
            call.reject("Bluetooth permission denied");
            return;
        }
        continueWith(call);
    }

    private void continueWith(PluginCall call) {
        String address = call.getString("address");
        if (address != null && !address.isEmpty()) {
            connectByAddress(address, call);
        } else {
            showDevicePicker(call);
        }
    }

    private void connectByAddress(String address, PluginCall call) {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) { call.reject("Bluetooth not supported"); return; }
            if (!adapter.isEnabled()) { call.reject("Bluetooth is off"); return; }
            connectTo(adapter.getRemoteDevice(address), call);
        } catch (Exception e) {
            call.reject("Connect failed: " + e.getMessage(), e);
        }
    }

    @PluginMethod
    public void isConnected(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("connected", socket != null && socket.isConnected() && out != null);
        ret.put("address", connectedAddress);
        call.resolve(ret);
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
        new Thread(() -> {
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
        }).start();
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
