package com.xiaofu.server.service;
import com.xiaofu.pojo.Entities.*;
import com.xiaofu.pojo.Requests.*;
import com.xiaofu.pojo.Views.*;
import java.util.List;
import java.util.Map;
public interface ShopService {
    List<CartView> cart();CartView saveCart(String id,CartEdit body);void deleteCart(String id);
    List<Address> addresses();Address saveAddress(String id,Address body);void deleteAddress(String id);
    OrderView createOrder(CreateOrder body);List<OrderView> orders(String schoolId,String status,String keyword,boolean admin);
    OrderView order(String id,boolean admin);OrderView cancel(String id,boolean admin);OrderView pay(String id,Payment body);OrderView complete(String id);OrderView ship(String id,Ship body);
    Map<String,String> createWechatPayment(String id);void handlePaidNotify(String orderNo);
}
