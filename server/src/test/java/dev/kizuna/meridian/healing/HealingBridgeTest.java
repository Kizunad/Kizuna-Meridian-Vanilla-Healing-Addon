package dev.kizuna.meridian.healing;

import dev.kizuna.meridian.protocol.HealthHostProtobuf;
import dev.kizuna.meridian.protocol.pb.HealthHostMessages.HealthHostResponse;
import dev.kizuna.meridian.server.BodyHealthHost;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertThrows;

/** 宿主桥的装配校验（云端审查 C2 L7）。 */
public class HealingBridgeTest {
    @Test
    public void missingActivityHostIsAnAssemblyError() {
        // 伤势的能力修正必须经活动宿主提交；没有活动宿主跟没有健康宿主一样，是装配错误，启动即报。
        BodyHealthHost unbound = request -> respond(request, HealthHostResponse.newBuilder().setUnbound(true));
        assertThrows(IllegalArgumentException.class, () -> new HealingBridge(List.of(unbound), List.of()));
    }

    private static byte[] respond(byte[] payload, HealthHostResponse.Builder response) {
        var request = HealthHostProtobuf.decodeRequest(payload);
        return HealthHostProtobuf.encodeResponse(response.setProtocolVersion(1)
                .setRequestId(request.getRequestId()).build());
    }
}
