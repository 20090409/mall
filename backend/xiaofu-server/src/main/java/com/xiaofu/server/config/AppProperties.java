package com.xiaofu.server.config;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
@Data @Component @ConfigurationProperties(prefix="xiaofu")
public class AppProperties {
    private String jwtSecret,adminPassword,uploadDir,seedFile,loadTestRunId,wechatAppId,wechatAppSecret;
    private String wechatMchId,wechatMchSerialNo,wechatPrivateKeyPath,wechatApiV3Key,wechatNotifyUrl,wechatPlatformCertPath;
    private boolean devLoginEnabled,mockPaymentEnabled;
    private int maxConcurrentRequests=160;
    private int passwordWorkers=Math.max(2,Math.min(8,Runtime.getRuntime().availableProcessors()/2));
    private long passwordWaitMillis=8000;
}
