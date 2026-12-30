package com.xiaofu.server.controller;
import com.xiaofu.common.Result;
import com.xiaofu.pojo.Requests.Login;
import com.xiaofu.pojo.Requests.Profile;
import com.xiaofu.server.service.AuthService;
import com.xiaofu.server.config.AppProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api")
public class AuthController {
    private final AuthService service;private final AppProperties props;
    public AuthController(AuthService service,AppProperties props){this.service=service;this.props=props;}
    @GetMapping("/health") public Result<?> health(){
        Map<String,Object> data=new LinkedHashMap<>(Map.of("app","xiaofu-mall","status","UP","paymentMode","MOCK"));
        if(props.getLoadTestRunId()!=null&&!props.getLoadTestRunId().isBlank()){
            data.put("loadTest",true);data.put("loadTestRunId",props.getLoadTestRunId());
        }
        return Result.ok(data);
    }
    @PostMapping("/admin/auth/login") public Result<?> admin(@RequestBody Login body){return Result.ok(service.login(body,"ADMIN"));}
    @PostMapping("/user/auth/login") public Result<?> login(@RequestBody Login body){return Result.ok(service.login(body,"USER"));}
    @PostMapping("/user/auth/register") public Result<?> register(@RequestBody Login body){return Result.ok(service.register(body));}
    @PostMapping("/user/auth/dev-login") public Result<?> dev(@RequestBody Login body){return Result.ok(service.devLogin(body));}
    @PostMapping("/user/auth/wechat-login") public Result<?> wechat(@RequestBody Login body){return Result.ok(service.wechatLogin(body));}
    @PutMapping("/user/profile") public Result<?> profile(@RequestBody Profile body){return Result.ok(service.updateProfile(body));}
}
