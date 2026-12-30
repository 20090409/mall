package com.xiaofu.server.service;
import com.xiaofu.pojo.Entities.Aftersale;
import com.xiaofu.pojo.Requests.*;
import java.util.List;
import java.util.Map;
public interface BusinessService {
    List<Aftersale> aftersales(String schoolId,String status,boolean admin);Aftersale request(AfterRequest body);Aftersale process(String id,AfterProcess body);
    Map<String,Object> summary(String schoolId);Map<String,Object> trend(String schoolId,String range);
}
