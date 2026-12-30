package com.xiaofu.server.service.impl;
import com.xiaofu.common.BusinessException;
import com.xiaofu.common.CurrentUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.User;
import com.xiaofu.pojo.Requests.Login;
import com.xiaofu.pojo.Requests.Profile;
import com.xiaofu.server.config.*;
import com.xiaofu.server.mapper.Repository;
import com.xiaofu.server.mapper.DeviceUserMapper;
import com.xiaofu.server.service.AuthService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import static com.xiaofu.common.BusinessException.require;
@Service
public class AuthServiceImpl implements AuthService {
    private final Repository repo;private final JwtService jwt;private final AppProperties props;private final Clock clock;
    private final PasswordWorkLimiter passwordWork;private final DeviceUserMapper devices;private final ObjectMapper json;
    private final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(11);
    public AuthServiceImpl(Repository repo,JwtService jwt,AppProperties props,Clock clock,PasswordWorkLimiter passwordWork,DeviceUserMapper devices,ObjectMapper json){this.repo=repo;this.jwt=jwt;this.props=props;this.clock=clock;this.passwordWork=passwordWork;this.devices=devices;this.json=json;}
    public Map<String,Object> session(User user){return Map.of("token",jwt.issue(user.getId(),user.getRole()),"user",Map.of("id",user.getId(),"username",user.getUsername(),"name",user.getNickname(),"nickname",user.getNickname(),"avatar",Objects.toString(user.getAvatarUrl(),""),"role",user.getRole()),"paymentMode","MOCK");}
    @Override public Map<String,Object> login(Login body,String role){
        require(body.getUsername()!=null&&body.getPassword()!=null,"请输入账号和密码");
        List<User> users=repo.list(User.class,Map.of("username",body.getUsername().trim()));
        require(!users.isEmpty(),"账号或密码错误");User u=users.get(0);
        require(role.equals(u.getRole())&&!u.getPasswordHash().startsWith("!")&&passwordWork.execute(()->encoder.matches(body.getPassword(),u.getPasswordHash())),"账号或密码错误");return session(u);
    }
    // Password hashing must not hold a database connection while waiting for CPU capacity.
    // The final single-row insert is atomic; the username unique index resolves races.
    @Override public Map<String,Object> register(Login body){
        require(body.getUsername()!=null&&body.getUsername().matches("[a-zA-Z0-9_]{3,32}"),"账号须为3至32位字母、数字或下划线");
        require(body.getPassword()!=null&&body.getPassword().length()>=8&&body.getPassword().getBytes(StandardCharsets.UTF_8).length<=72,"密码须至少8位且不超过72字节");
        require(repo.list(User.class,Map.of("username",body.getUsername())).isEmpty(),"账号已存在");
        User u=create(body.getUsername(),body.getPassword(),body.getNickname(),"USER");return session(u);
    }
    @Override @Transactional(isolation=Isolation.READ_COMMITTED) public Map<String,Object> devLogin(Login body){
        require(props.isDevLoginEnabled(),"开发体验登录未启用");require(body.getDeviceId()!=null&&body.getDeviceId().matches("[A-Za-z0-9_-]{16,100}"),"设备标识不正确");
        String username;
        try{username="dev_"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body.getDeviceId().getBytes(StandardCharsets.UTF_8))).substring(0,40);}catch(Exception e){throw new IllegalStateException(e);}
        List<User> existing=repo.list(User.class,Map.of("username",username));
        User u;
        if(existing.isEmpty()){
            // Device experience login has no password credential; never weaken real password hashing.
            u=new User();u.setId(Repository.id());u.setUsername(username);u.setNickname(nickname(body.getNickname()));
            u.setRole("USER");u.setPasswordHash("!DEV_ONLY!"+Repository.id());u.setCreatedAt(LocalDateTime.now(clock));
            devices.insertIfAbsent(u);u=repo.list(User.class,Map.of("username",username)).get(0);
        }else u=existing.get(0);
        return session(u);
    }
    @Override @Transactional(isolation=Isolation.READ_COMMITTED) public Map<String,Object> wechatLogin(Login body){
        require(props.getWechatAppId()!=null&&!props.getWechatAppId().isBlank()&&props.getWechatAppSecret()!=null&&!props.getWechatAppSecret().isBlank(),"微信登录未配置");
        require(body.getCode()!=null&&!body.getCode().isBlank(),"缺少微信登录凭证");
        String openid=wechatOpenid(body.getCode());
        List<User> existing=repo.list(User.class,Map.of("openid",openid));
        User u;
        if(existing.isEmpty()){
            u=new User();u.setId(Repository.id());u.setUsername("wx_"+openid);u.setNickname(wechatNickname());u.setRole("USER");u.setOpenid(openid);u.setPasswordHash("!WECHAT!"+Repository.id());u.setCreatedAt(LocalDateTime.now(clock));repo.insert(u);
        }else u=existing.get(0);
        return session(u);
    }
    @Override @Transactional public Map<String,Object> updateProfile(Profile body){
        User u=repo.lock(User.class,CurrentUser.id());require(u!=null,"用户不存在");
        if(body.getNickname()!=null){
            require(!body.getNickname().isBlank()&&body.getNickname().trim().length()<=100,"昵称不能为空且最多100字");
            u.setNickname(body.getNickname().trim());
        }
        if(body.getAvatarUrl()!=null){
            require(body.getAvatarUrl().isBlank()||body.getAvatarUrl().matches("/uploads/[A-Za-z0-9_.-]+\\.(?i:jpg|jpeg|png|webp|gif)"),"头像地址不正确");
            u.setAvatarUrl(body.getAvatarUrl().isBlank()?null:body.getAvatarUrl());
        }
        repo.update(u);return session(u);
    }
    private String wechatOpenid(String code){
        try{
            String url="https://api.weixin.qq.com/sns/jscode2session?appid="+props.getWechatAppId()+"&secret="+props.getWechatAppSecret()+"&js_code="+code+"&grant_type=authorization_code";
            HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            HttpRequest req=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).GET().build();
            HttpResponse<String> resp=client.send(req,HttpResponse.BodyHandlers.ofString());
            JsonNode node=json.readTree(resp.body());
            if(node.has("errcode")&&node.get("errcode").asInt()!=0)throw new BusinessException("微信登录失败："+node.path("errmsg").asText("请重试"));
            JsonNode openidNode=node.get("openid");
            require(openidNode!=null&&!openidNode.isNull()&&!openidNode.asText().isBlank(),"微信登录失败，请重试");
            return openidNode.asText();
        }catch(BusinessException e){throw e;}
        catch(Exception e){throw new BusinessException("微信登录失败，请稍后重试");}
    }
    /** 微信用户默认昵称：微信用户 + 6位随机编号，冲突时重试，保证不重复。 */
    private String wechatNickname(){
        java.util.concurrent.ThreadLocalRandom rnd=java.util.concurrent.ThreadLocalRandom.current();
        for(int i=0;i<20;i++){
            String name="微信用户"+rnd.nextInt(100000,1000000);
            if(repo.list(User.class,Map.of("nickname",name)).isEmpty())return name;
        }
        return "微信用户"+Repository.id().substring(0,8);
    }
    private String nickname(String value){return value==null||value.isBlank()?"校服用户":value.substring(0,Math.min(100,value.length()));}
    public User create(String username,String password,String nickname,String role){
        User u=new User();u.setId(Repository.id());u.setUsername(username);u.setNickname(nickname(nickname));u.setRole(role);u.setPasswordHash(passwordWork.execute(()->encoder.encode(password)));u.setCreatedAt(LocalDateTime.now(clock));repo.insert(u);return u;
    }
}
