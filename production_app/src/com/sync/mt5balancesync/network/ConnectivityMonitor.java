package com.sync.mt5balancesync.network;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

/**
 * ConnectivityMonitor checks network availability without assuming Wi-Fi or Cellular exclusively.
 * Cellular is the expected primary mode; Wi-Fi and Hotspot are transparently supported.
 */
public class ConnectivityMonitor {

    public static boolean isOnline(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network activeNetwork = cm.getActiveNetwork();
            if (activeNetwork == null) return false;
            NetworkCapabilities nc = cm.getNetworkCapabilities(activeNetwork);
            return nc != null && (
                    nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            );
        } catch (Throwable t) {
            return false;
        }
    }

    public static String getActiveNetworkType(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "NONE";
            Network activeNetwork = cm.getActiveNetwork();
            if (activeNetwork == null) return "DISCONNECTED";
            NetworkCapabilities nc = cm.getNetworkCapabilities(activeNetwork);
            if (nc == null) return "UNKNOWN";

            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return "CELLULAR";
            } else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return "WIFI";
            } else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                return "ETHERNET";
            }
            return "OTHER";
        } catch (Throwable t) {
            return "ERROR";
        }
    }
}
