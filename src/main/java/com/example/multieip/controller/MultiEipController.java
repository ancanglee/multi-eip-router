package com.example.multieip.controller;

import com.example.multieip.service.ExternalRequestService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

@RestController
public class MultiEipController {

    private static final Logger log = LoggerFactory.getLogger(MultiEipController.class);

    private final ExternalRequestService externalRequestService;

    @Value("${app.eth0.ip:10.0.1.10}")
    private String eth0Ip;

    @Value("${app.eth1.ip:10.0.1.20}")
    private String eth1Ip;

    public MultiEipController(ExternalRequestService externalRequestService) {
        this.externalRequestService = externalRequestService;
    }

    @GetMapping(value = "/a/b.html", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> handleRequest(@RequestParam String user, HttpServletRequest request) {
        String userLower = user.toLowerCase();
        Set<String> validUsers = Set.of("a", "b");
        String clientIp = getClientIp(request);
        String requestId = String.valueOf(System.currentTimeMillis());

        if (!validUsers.contains(userLower)) {
            log.warn("[RequestId={}] Invalid user parameter: {} from client: {}", requestId, user, clientIp);
            return ResponseEntity.badRequest()
                    .body("<h1>Error</h1><p>Invalid user. Use: " + validUsers + "</p>");
        }

        String interfaceName = externalRequestService.getInterfaceName(userLower);
        String privateIp = userLower.equals("a") ? eth0Ip : eth1Ip;

        // 记录请求开始
        log.info("[RequestId={}] Request received - User: {}, ClientIP: {}, Interface: {}, PrivateIP: {}", 
                requestId, userLower, clientIp, interfaceName, privateIp);

        long startTime = System.currentTimeMillis();
        String externalResult = externalRequestService.requestViaInterface(interfaceName);
        long duration = System.currentTimeMillis() - startTime;

        // 记录请求完成
        log.info("[RequestId={}] Request completed - User: {}, Interface: {}, Duration: {}ms, ExternalResult: {}", 
                requestId, userLower, interfaceName, duration, externalResult.replace("\n", " ").trim());

        String html = buildResponseHtml(userLower, interfaceName, privateIp, externalResult);
        return ResponseEntity.ok(html);
    }

    private String getClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return xForwardedFor.split(",")[0].trim();
        }
        String xRealIp = request.getHeader("X-Real-IP");
        if (xRealIp != null && !xRealIp.isEmpty()) {
            return xRealIp;
        }
        return request.getRemoteAddr();
    }

    @GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
    public String index() {
        return """
            <!DOCTYPE html>
            <html>
            <head><title>Multi-EIP Demo</title></head>
            <body>
            <h1>Multi-EIP Demo (Java)</h1>
            <p>根据用户参数选择不同的出口 IP 发起外部请求</p>
            <h2>使用方法</h2>
            <ul>
                <li><a href="/a/b.html?user=a">用户 A (通过 EIP1/eth0)</a></li>
                <li><a href="/a/b.html?user=b">用户 B (通过 EIP2/eth1)</a></li>
            </ul>
            <h2>当前配置</h2>
            <ul>
                <li>ETH0_IP: %s</li>
                <li>ETH1_IP: %s</li>
            </ul>
            </body>
            </html>
            """.formatted(eth0Ip, eth1Ip);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "OK");
    }

    private String buildResponseHtml(String user, String iface, String privateIp, String extResult) {
        return """
            <!DOCTYPE html>
            <html>
            <head><title>Multi-EIP Demo - Result</title></head>
            <body>
            <h1>Multi-EIP Demo Response</h1>
            <h2>请求信息</h2>
            <table border="1" cellpadding="8">
                <tr><td><strong>用户</strong></td><td>%s</td></tr>
                <tr><td><strong>网卡</strong></td><td>%s</td></tr>
                <tr><td><strong>私有 IP</strong></td><td>%s</td></tr>
            </table>
            <h2>外部请求结果</h2>
            <p>请求 httpbin.org/ip（显示出口公网 IP）:</p>
            <pre style="background:#f4f4f4;padding:10px;">%s</pre>
            <p><a href="/">返回首页</a></p>
            </body>
            </html>
            """.formatted(user, iface, privateIp, extResult);
    }
}
