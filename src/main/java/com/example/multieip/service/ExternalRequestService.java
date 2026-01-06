package com.example.multieip.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;

@Service
public class ExternalRequestService {

    private static final Logger log = LoggerFactory.getLogger(ExternalRequestService.class);
    private static final String TARGET_URL = "https://httpbin.org/ip";
    private static final int TIMEOUT_SECONDS = 15;

    @Value("${app.primary.interface:ens5}")
    private String primaryInterface;

    @Value("${app.secondary.interface:ens6}")
    private String secondaryInterface;

    /**
     * 根据用户选择的网卡标识获取实际网卡名称
     */
    public String getInterfaceName(String userChoice) {
        return "a".equals(userChoice) ? primaryInterface : secondaryInterface;
    }

    /**
     * 通过指定网卡发起外部请求
     * 使用 curl --interface 参数绑定出口网卡
     */
    public String requestViaInterface(String interfaceName) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "curl", "-s", "-4",
                    "--interface", interfaceName,
                    "--connect-timeout", "10",
                    TARGET_URL
            );
            pb.redirectErrorStream(true);

            Process process = pb.start();
            StringBuilder output = new StringBuilder();

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            boolean finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                return "Error: Request timeout";
            }

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                log.warn("curl exited with code {} for interface {}", exitCode, interfaceName);
                return "Error: curl exit code " + exitCode + "\n" + output;
            }

            return output.toString().trim();

        } catch (Exception e) {
            log.error("Failed to execute request via {}", interfaceName, e);
            return "Error: " + e.getMessage();
        }
    }
}
