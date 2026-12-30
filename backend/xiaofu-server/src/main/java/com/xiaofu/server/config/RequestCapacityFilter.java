package com.xiaofu.server.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.common.Result;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import javax.servlet.*;
import javax.servlet.http.*;
import java.io.IOException;
import java.util.concurrent.Semaphore;

/** Reject overload promptly instead of growing unbounded database and worker queues. */
@Component @Order(Ordered.HIGHEST_PRECEDENCE+20)
public class RequestCapacityFilter extends OncePerRequestFilter {
    private final Semaphore slots;
    private final ObjectMapper json;
    public RequestCapacityFilter(AppProperties props,ObjectMapper json){
        this.slots=new Semaphore(Math.max(1,props.getMaxConcurrentRequests()));this.json=json;
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest req){
        return !req.getRequestURI().startsWith("/api/")||req.getRequestURI().equals("/api/health")||req.getMethod().equals("OPTIONS");
    }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
        if(!slots.tryAcquire()){
            res.setStatus(503);res.setHeader("Retry-After","1");res.setContentType("application/json;charset=UTF-8");
            json.writeValue(res.getWriter(),Result.error("当前访问较多，请稍后重试"));return;
        }
        try{chain.doFilter(req,res);}finally{slots.release();}
    }
}
