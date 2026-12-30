package com.xiaofu.server;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.time.Clock;
import java.time.ZoneId;
@SpringBootApplication(scanBasePackages="com.xiaofu")
@EnableScheduling
public class XiaofuApplication {
    public static void main(String[] args){SpringApplication.run(XiaofuApplication.class,args);}
    @Bean public Clock businessClock(){return Clock.system(ZoneId.of("Asia/Shanghai"));}
}
