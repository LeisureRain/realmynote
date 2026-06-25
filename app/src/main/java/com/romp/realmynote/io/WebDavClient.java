package com.romp.realmynote.io;

import android.util.Base64;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.ProtocolException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * 极简 WebDAV 客户端：纯 {@link HttpURLConnection} + Basic Auth，零三方依赖。
 * 只做备份需要的两件事：上传一个文件（PUT，父目录不存在时自动 MKCOL）、测试连通性。
 */
public class WebDavClient {

    private static final int CONNECT_TIMEOUT = 15000;
    private static final int READ_TIMEOUT = 15000;

    /** WebDAV 操作失败时抛出，message 为面向用户的中文原因。 */
    public static class WebDavException extends IOException {
        public WebDavException(String message) {
            super(message);
        }
    }

    /**
     * 上传字节到 {@code baseUrl + remotePath}。若上传得到 409（父集合不存在），
     * 逐级 MKCOL 建目录后重试一次。
     *
     * @param baseUrl    服务器根，如 https://dav.jianguoyun.com/dav/
     * @param user       账号
     * @param pass       密码 / 应用授权码
     * @param remotePath 相对路径，如 realmynote/backup.json（前导斜杠可有可无）
     */
    public static void put(String baseUrl, String user, String pass,
                           String remotePath, byte[] data, boolean insecure) throws IOException {
        URL url = resolve(baseUrl, remotePath);
        int code = doPut(url, user, pass, data, insecure);
        if (code == 409) {
            mkcolParents(baseUrl, user, pass, remotePath, insecure);
            code = doPut(url, user, pass, data, insecure);
        }
        if (!isSuccess(code)) {
            throw new WebDavException(describe(code));
        }
    }

    /**
     * 测试连接：对远程目录发一次 PROPFIND（Depth:0）。成功返回 true，
     * 失败抛出带中文原因的 {@link WebDavException}。
     */
    public static boolean testConnection(String baseUrl, String user, String pass,
                                         String remoteDir, boolean insecure) throws IOException {
        URL url = resolve(baseUrl, remoteDir == null ? "" : remoteDir);
        HttpURLConnection conn = open(url, user, pass, insecure);
        try {
            setMethod(conn, "PROPFIND");
            conn.setRequestProperty("Depth", "0");
            conn.setRequestProperty("Content-Length", "0");
            int code = conn.getResponseCode();
            // 目录已存在(207/200)算通；404 说明账号通但目录还没建，备份时会自动建，也算通过
            if (isSuccess(code) || code == 207 || code == 404) {
                return true;
            }
            throw new WebDavException(describe(code));
        } finally {
            conn.disconnect();
        }
    }

    // ---------- 内部实现 ----------

    private static int doPut(URL url, String user, String pass, byte[] data, boolean insecure)
            throws IOException {
        HttpURLConnection conn = open(url, user, pass, insecure);
        try {
            setMethod(conn, "PUT");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(data);
                os.flush();
            }
            return conn.getResponseCode();
        } finally {
            conn.disconnect();
        }
    }

    /** 对 remotePath 的每一级父目录自上而下 MKCOL（已存在返回 405，忽略）。 */
    private static void mkcolParents(String baseUrl, String user, String pass,
                                     String remotePath, boolean insecure) throws IOException {
        String path = trimSlashes(remotePath);
        int lastSlash = path.lastIndexOf('/');
        if (lastSlash < 0) {
            return; // 文件直接在根目录下，无需建目录
        }
        String dirPath = path.substring(0, lastSlash);
        String[] segments = dirPath.split("/");
        StringBuilder acc = new StringBuilder();
        for (String seg : segments) {
            if (seg.isEmpty()) {
                continue;
            }
            acc.append(seg).append('/');
            mkcol(resolve(baseUrl, acc.toString()), user, pass, insecure);
        }
    }

    private static void mkcol(URL url, String user, String pass, boolean insecure) throws IOException {
        HttpURLConnection conn = open(url, user, pass, insecure);
        try {
            setMethod(conn, "MKCOL");
            int code = conn.getResponseCode();
            // 201 新建成功；405/301 多为已存在；都不算错误
            if (code != 201 && code != 405 && code != 301 && !isSuccess(code)) {
                throw new WebDavException(describe(code));
            }
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection open(URL url, String user, String pass, boolean insecure)
            throws IOException {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(CONNECT_TIMEOUT);
        conn.setReadTimeout(READ_TIMEOUT);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("Authorization", basicAuth(user, pass));
        if (insecure && conn instanceof HttpsURLConnection) {
            applyInsecureTls((HttpsURLConnection) conn);
        }
        return conn;
    }

    /** 信任所有证书 + 跳过主机名校验，仅用于用户显式开启「信任自签名证书」时连接自有 NAS。 */
    private static void applyInsecureTls(HttpsURLConnection https) throws IOException {
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, new SecureRandom());
            https.setSSLSocketFactory(ctx.getSocketFactory());
            https.setHostnameVerifier((hostname, session) -> true);
        } catch (Exception e) {
            throw new WebDavException("初始化 HTTPS 失败：" + e.getMessage());
        }
    }

    /**
     * 设置请求方法。标准 {@link HttpURLConnection#setRequestMethod} 只认固定方法表，
     * 会拒绝 WebDAV 的 PROPFIND / MKCOL，故失败时用反射直接改底层 method 字段。
     */
    private static void setMethod(HttpURLConnection conn, String method)
            throws ProtocolException {
        try {
            conn.setRequestMethod(method);
            return;
        } catch (ProtocolException standardRejected) {
            // 走反射兜底
        }
        try {
            Object target = conn;
            // HTTPS 连接是包装类，真正发请求的是其 delegate
            try {
                Field delegate = conn.getClass().getDeclaredField("delegate");
                delegate.setAccessible(true);
                Object d = delegate.get(conn);
                if (d != null) {
                    target = d;
                }
            } catch (NoSuchFieldException ignored) {
                // 普通 HTTP 连接没有 delegate，直接改 conn 自身
            }
            Field methodField = findField(target.getClass(), "method");
            methodField.setAccessible(true);
            methodField.set(target, method);
        } catch (Exception e) {
            throw new ProtocolException("当前环境不支持 " + method + " 请求方法");
        }
    }

    /** 沿继承链查找字段（method 声明在 java.net.HttpURLConnection 基类）。 */
    private static Field findField(Class<?> cls, String name) throws NoSuchFieldException {
        for (Class<?> k = cls; k != null; k = k.getSuperclass()) {
            try {
                return k.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                // 继续向上找
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static String basicAuth(String user, String pass) {
        String raw = (user == null ? "" : user) + ":" + (pass == null ? "" : pass);
        return "Basic " + Base64.encodeToString(
                raw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    /** 拼接根地址与相对路径，避免重复 / 或丢失 /。 */
    private static URL resolve(String baseUrl, String remotePath) throws IOException {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            throw new WebDavException("服务器地址为空");
        }
        String base = baseUrl.trim();
        if (!base.endsWith("/")) {
            base = base + "/";
        }
        String rel = trimSlashes(remotePath == null ? "" : remotePath.trim());
        try {
            return new URL(base + rel);
        } catch (MalformedURLException e) {
            throw new WebDavException("服务器地址格式不正确");
        }
    }

    private static String trimSlashes(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) == '/') {
            start++;
        }
        return s.substring(start);
    }

    private static boolean isSuccess(int code) {
        return code >= 200 && code < 300;
    }

    /** 把 HTTP 状态码翻译成面向用户的中文原因。 */
    private static String describe(int code) {
        switch (code) {
            case 401:
                return "认证失败（账号或密码错误）";
            case 403:
                return "无权限访问该路径（403）";
            case 404:
                return "路径不存在（404）";
            case 405:
                return "服务器不支持该操作（405）";
            case 409:
                return "远程目录不存在且无法创建（409）";
            case 423:
                return "远程文件被锁定（423）";
            case 507:
                return "服务器存储空间不足（507）";
            default:
                if (code >= 500) {
                    return "服务器错误（" + code + "）";
                }
                return "请求失败（HTTP " + code + "）";
        }
    }
}
