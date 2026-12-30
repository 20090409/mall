package com.xiaofu.server.config;

import org.springframework.stereotype.Component;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Bound expensive password work separately so login bursts leave capacity for browsing. */
@Component
public class PasswordWorkLimiter {
    private final Semaphore slots;
    private final long waitMillis;
    public PasswordWorkLimiter(AppProperties props){
        slots=new Semaphore(Math.max(1,props.getPasswordWorkers()),true);
        waitMillis=Math.max(1,props.getPasswordWaitMillis());
    }
    public <T>T execute(Supplier<T> work){
        boolean acquired=false;
        try{
            acquired=slots.tryAcquire(waitMillis,TimeUnit.MILLISECONDS);
            if(!acquired)throw new ServiceBusyException("登录请求较多，请稍后重试");
            return work.get();
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();throw new ServiceBusyException("登录已中断，请重试");
        }finally{if(acquired)slots.release();}
    }
}
