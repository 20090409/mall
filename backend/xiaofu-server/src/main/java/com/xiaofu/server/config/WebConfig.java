package com.xiaofu.server.config;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.common.CurrentUser;
import com.xiaofu.common.Result;
import com.xiaofu.pojo.Entities.User;
import com.xiaofu.server.mapper.Repository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.http.CacheControl;
import java.time.Duration;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;
import javax.servlet.http.*;
import java.nio.file.Paths;
@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final JwtService jwt;private final ObjectMapper json;private final Repository repo;private final AppProperties props;
    public WebConfig(JwtService jwt,ObjectMapper json,Repository repo,AppProperties props){this.jwt=jwt;this.json=json;this.repo=repo;this.props=props;}
    @Override public void addInterceptors(InterceptorRegistry registry){
        registry.addInterceptor(new HandlerInterceptor(){
            @Override public boolean preHandle(HttpServletRequest req,HttpServletResponse res,Object handler)throws Exception{
                CurrentUser.clear();if(req.getMethod().equals("OPTIONS"))return true;
                String path=req.getRequestURI(),role=path.startsWith("/api/admin/")?"ADMIN":"USER";
                Claims claims;
                try{
                    String header=req.getHeader("Authorization");if(header==null||!header.startsWith("Bearer "))throw new IllegalArgumentException();
                    claims=jwt.parse(header.substring(7));
                }catch(JwtException|IllegalArgumentException ex){write(res,401,"登录已失效，请重新登录");return false;}
                // A temporary pool/database failure is overload, not an invalid login.
                User user=repo.get(User.class,claims.getSubject());
                if(user==null||!user.getRole().equals(claims.get("role"))){write(res,401,"登录已失效，请重新登录");return false;}
                if(!role.equals(user.getRole())){write(res,403,"没有访问权限");return false;}
                CurrentUser.set(user.getId(),user.getRole());return true;
            }
            @Override public void afterCompletion(HttpServletRequest a,HttpServletResponse b,Object c,Exception d){CurrentUser.clear();}
        }).addPathPatterns("/api/admin/**","/api/user/**").excludePathPatterns("/api/admin/auth/login","/api/user/auth/**");
    }
    private void write(HttpServletResponse res,int status,String message)throws Exception{res.setStatus(status);res.setContentType("application/json;charset=UTF-8");json.writeValue(res.getWriter(),Result.error(message));}
    @Override public void addCorsMappings(CorsRegistry registry){registry.addMapping("/**").allowedOriginPatterns("http://localhost:*","http://127.0.0.1:*").allowedMethods("GET","POST","PUT","DELETE","OPTIONS").allowedHeaders("Authorization","Content-Type").maxAge(3600);}
    @Override public void addResourceHandlers(ResourceHandlerRegistry registry){registry.addResourceHandler("/uploads/**").addResourceLocations(Paths.get(props.getUploadDir()).toAbsolutePath().normalize().toUri().toString()).setCacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic());}
    @Override public void addViewControllers(ViewControllerRegistry registry){
        registry.addRedirectViewController("/admin","/admin/index.html");registry.addRedirectViewController("/admin/","/admin/index.html");
        registry.addRedirectViewController("/shop","/shop/index.html");registry.addRedirectViewController("/shop/","/shop/index.html");
    }
}
