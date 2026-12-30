package com.xiaofu.server.service;
import com.xiaofu.pojo.Requests.Login;
import com.xiaofu.pojo.Requests.Profile;
import java.util.Map;
public interface AuthService {Map<String,Object> login(Login body,String role);Map<String,Object> register(Login body);Map<String,Object> devLogin(Login body);Map<String,Object> wechatLogin(Login body);Map<String,Object> updateProfile(Profile body);}
