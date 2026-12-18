package com.hatopigeon.cubictimer.battle;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * Sends and receives the small battle messages through Supabase Realtime "broadcast" (a Phoenix
 * channel over a web socket). It is the same protocol the website uses, so an app and a browser can
 * battle each other. Nothing is stored on the server. Callbacks always arrive on the main thread.
 */
public class BattleTransport {
    public interface Listener {
        /** "open", "lost" or "error", with the reason when there is one (an HTTP code, the server's words, a network error). */
        void onStatus(String status, String detail);

        void onMessage(JSONObject message);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final OkHttpClient client = new OkHttpClient.Builder()
            .pingInterval(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build();
    private final String url;
    private final String key;
    private final String topic;
    private final Listener listener;

    private WebSocket socket;
    private boolean joined = false;
    private boolean closed = false;
    private int ref = 0;
    private int retry = 0;
    private String detail = "";

    private final Runnable heartbeat = new Runnable() {
        @Override
        public void run() {
            if (closed) return;
            sendRaw("phoenix", "heartbeat", new JSONObject());
            main.postDelayed(this, 25000);
        }
    };

    public BattleTransport(String supabaseUrl, String anonKey, String code, Listener listener) {
        String base = supabaseUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String ws = base.replaceFirst("^http", "ws");
        String k = anonKey.trim();
        String enc;
        try {
            enc = URLEncoder.encode(k, "UTF-8");
        } catch (Exception e) {
            enc = k;
        }
        this.url = ws + "/realtime/v1/websocket?apikey=" + enc + "&vsn=1.0.0";
        this.key = k;
        this.topic = "realtime:ztroom-" + code.toLowerCase(java.util.Locale.US);
        this.listener = listener;
        connect();
    }

    private void connect() {
        if (closed) return;
        joined = false;
        try {
            socket = client.newWebSocket(new Request.Builder().url(url).build(), new WebSocketListener() {
                @Override
                public void onOpen(WebSocket webSocket, Response response) {
                    main.post(() -> {
                        if (closed) return;
                        retry = 0;
                        try {
                            JSONObject broadcast = new JSONObject().put("self", false).put("ack", false);
                            JSONObject config = new JSONObject()
                                    .put("broadcast", broadcast)
                                    .put("presence", new JSONObject().put("key", ""))
                                    .put("postgres_changes", new org.json.JSONArray())
                                    .put("private", false);
                            JSONObject payload = new JSONObject().put("config", config).put("access_token", key);
                            ref++;
                            JSONObject join = new JSONObject()
                                    .put("topic", topic).put("event", "phx_join").put("payload", payload)
                                    .put("ref", String.valueOf(ref)).put("join_ref", String.valueOf(ref));
                            webSocket.send(join.toString());
                        } catch (Exception ignored) {
                        }
                        main.removeCallbacks(heartbeat);
                        main.postDelayed(heartbeat, 25000);
                    });
                }

                @Override
                public void onMessage(WebSocket webSocket, String text) {
                    main.post(() -> handle(text));
                }

                @Override
                public void onClosed(WebSocket webSocket, int code, String reason) {
                    final String why = "closed by the server (" + code + (reason == null || reason.isEmpty() ? "" : ": " + reason) + ")";
                    main.post(() -> {
                        detail = why;
                        lost();
                    });
                }

                @Override
                public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                    String why;
                    if (response != null) {
                        why = "HTTP " + response.code() + (response.message() == null || response.message().isEmpty() ? "" : " " + response.message());
                    } else {
                        String m = t == null ? "" : String.valueOf(t.getMessage());
                        why = (t == null ? "failed" : t.getClass().getSimpleName()) + (m.isEmpty() || "null".equals(m) ? "" : ": " + m);
                    }
                    final String w = why;
                    main.post(() -> {
                        detail = w;
                        lost();
                    });
                }
            });
        } catch (Exception e) {
            listener.onStatus("error", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void lost() {
        main.removeCallbacks(heartbeat);
        if (closed) return;
        boolean wasJoined = joined;
        joined = false;
        listener.onStatus(wasJoined || retry > 0 ? "lost" : "error", detail);
        retry++;
        main.postDelayed(this::connect, Math.min(8000, 800L * retry));
    }

    private void handle(String text) {
        if (closed) return;
        try {
            JSONObject m = new JSONObject(text);
            if (!topic.equals(m.optString("topic"))) return;
            String event = m.optString("event");
            JSONObject payload = m.optJSONObject("payload");
            if ("phx_reply".equals(event) && payload != null) {
                String status = payload.optString("status");
                if ("ok".equals(status) && !joined) {
                    joined = true;
                    detail = "";
                    listener.onStatus("open", "");
                } else if ("error".equals(status) && !joined) {
                    JSONObject resp = payload.optJSONObject("response");
                    String why = resp == null ? "" : resp.optString("reason", resp.optString("message", ""));
                    detail = "the server refused the room" + (why.isEmpty() ? "" : ": " + why);
                    listener.onStatus("error", detail);
                }
            } else if ("broadcast".equals(event) && payload != null) {
                JSONObject inner = payload.optJSONObject("payload");
                if (inner != null) listener.onMessage(inner);
            } else if ("phx_error".equals(event) || "phx_close".equals(event)) {
                joined = false;
                detail = "the room closed (" + event + ")";
                listener.onStatus("lost", detail);
            }
        } catch (Exception ignored) {
        }
    }

    private void sendRaw(String t, String event, JSONObject payload) {
        try {
            WebSocket s = socket;
            if (s == null) return;
            ref++;
            s.send(new JSONObject().put("topic", t).put("event", event).put("payload", payload)
                    .put("ref", String.valueOf(ref)).toString());
        } catch (Exception ignored) {
        }
    }

    /** Sends one message to everybody else on the channel. Dropped while not connected. */
    public void send(JSONObject message) {
        if (!joined || closed) return;
        try {
            JSONObject payload = new JSONObject().put("type", "broadcast").put("event", "m").put("payload", message);
            sendRaw(topic, "broadcast", payload);
        } catch (Exception ignored) {
        }
    }

    public void close() {
        closed = true;
        main.removeCallbacks(heartbeat);
        try {
            if (socket != null) socket.close(1000, "bye");
        } catch (Exception ignored) {
        }
        client.dispatcher().executorService().shutdown();
    }
}
