package com.xiaofu.server.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.Order;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RecordMapperSqlTest {
    private Map<String,Object> queryArguments(){
        Map<String,Object> args=new HashMap<>();args.put("table","mall_order");args.put("where",Map.of());
        args.put("containsColumns",List.of());args.put("keyword",null);args.put("orderBy",null);args.put("descending",false);return args;
    }
    @Test void unspecifiedSortUsesACompleteStableOrderByClause(){
        assertEquals("SELECT * FROM `mall_order` ORDER BY id ASC",RecordMapper.Sql.query(queryArguments()));
    }
    @Test void searchAndEqualityValuesRemainBoundParameters(){
        Map<String,Object> args=queryArguments();
        args.put("where",Map.of("school_id","school' OR 1=1 --"));args.put("containsColumns",List.of("order_no","consignee"));
        args.put("keyword","%a!!!_!%' or 1=1 --%");args.put("orderBy","created_at");args.put("descending",true);
        String sql=RecordMapper.Sql.query(args);
        assertTrue(sql.contains("`school_id` = #{where.school_id}"));
        assertTrue(sql.contains("LIKE #{keyword} ESCAPE '!'"));
        assertTrue(sql.endsWith("ORDER BY `created_at` DESC, id ASC"));
        assertFalse(sql.contains("OR 1=1"));assertFalse(sql.contains("a!!!_!%"));
        args.put("orderBy","created_at; DROP TABLE mall_order");
        assertThrows(IllegalArgumentException.class,()->RecordMapper.Sql.query(args));
    }
    @Test void repositoryEscapesLiteralWildcardsBeforeBindingSearchText()throws Exception{
        RecordMapper mapper=mock(RecordMapper.class);DataSource dataSource=mock(DataSource.class);
        Connection connection=mock(Connection.class);DatabaseMetaData metadata=mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);when(connection.getMetaData()).thenReturn(metadata);when(metadata.getDatabaseProductName()).thenReturn("H2");
        when(mapper.query(anyString(),anyMap(),anyList(),any(),any(),anyBoolean())).thenReturn(List.of());
        Repository repository=new Repository(mapper,new ObjectMapper(),dataSource);
        assertTrue(repository.query(Order.class,Map.of("school_id","s01"),List.of("order_no"),"  A!_%' OR 1=1 --  ",null,false).isEmpty());
        verify(mapper).query("mall_order",Map.of("school_id","s01"),List.of("order_no"),"%a!!!_!%' or 1=1 --%",null,false);
        assertThrows(IllegalArgumentException.class,()->repository.query(Order.class,Map.of(),List.of("nonexistent_column"),"anything",null,false));
    }
}
