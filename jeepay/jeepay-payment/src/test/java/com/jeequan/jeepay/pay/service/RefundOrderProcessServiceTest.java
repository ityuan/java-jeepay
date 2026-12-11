package com.jeequan.jeepay.pay.service;

import com.jeequan.jeepay.core.entity.RefundOrder;
import com.jeequan.jeepay.pay.rqrs.msg.ChannelRetMsg;
import com.jeequan.jeepay.service.impl.RefundOrderService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RefundOrderProcessServiceTest {
    @Test void verifiedResultRecoversInitialRefundAndDuplicateDoesNotCountAgain() {
        var orders=mock(RefundOrderService.class);var notify=mock(PayMchNotifyService.class);
        var service=new RefundOrderProcessService();ReflectionTestUtils.setField(service,"refundOrderService",orders);ReflectionTestUtils.setField(service,"payMchNotifyService",notify);
        var refund=new RefundOrder();refund.setRefundOrderId("R1");refund.setState(RefundOrder.STATE_INIT);
        when(orders.getById("R1")).thenReturn(refund);when(orders.updateInit2Ing("R1","HF-LONG-REFUND")).thenReturn(true);
        when(orders.updateIng2Success("R1","HF-LONG-REFUND")).thenReturn(true);
        var result=ChannelRetMsg.confirmSuccess("HF-LONG-REFUND");
        assertTrue(service.handleRefundOrder4Channel(result,refund));
        var calls=inOrder(orders);calls.verify(orders).getById("R1");calls.verify(orders).updateInit2Ing("R1","HF-LONG-REFUND");calls.verify(orders).updateIng2Success("R1","HF-LONG-REFUND");
        refund.setState(RefundOrder.STATE_SUCCESS);
        assertTrue(service.handleRefundOrder4Channel(result,refund));
        verify(orders,times(1)).updateIng2Success("R1","HF-LONG-REFUND");verifyNoInteractions(notify);
        assertFalse(service.handleRefundOrder4Channel(ChannelRetMsg.confirmFail("HF","ERR","failed"),refund));
        verify(orders,never()).updateIng2Fail(any(),any(),any(),any());
    }
}
