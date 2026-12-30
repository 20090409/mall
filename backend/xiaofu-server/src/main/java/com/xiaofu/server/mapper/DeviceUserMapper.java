package com.xiaofu.server.mapper;

import com.xiaofu.pojo.Entities.User;
import org.apache.ibatis.annotations.*;

@Mapper
public interface DeviceUserMapper {
    /** Unique username makes simultaneous first requests from the same device converge. */
    @Insert("INSERT INTO app_user(id,username,nickname,role,password_hash,created_at) VALUES(#{id},#{username},#{nickname},#{role},#{passwordHash},#{createdAt}) ON DUPLICATE KEY UPDATE username=username")
    int insertIfAbsent(User user);
}
