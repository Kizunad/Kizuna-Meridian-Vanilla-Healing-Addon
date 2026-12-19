package dev.kizuna.meridian.healing;

import dev.kizuna.meridian.core.*;
import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.protocol.HealthHostProtobuf;
import dev.kizuna.meridian.protocol.pb.HealthHostMessages.HealthHostRequest;
import dev.kizuna.meridian.protocol.pb.HealthHostMessages.HealthHostResponse;
import dev.kizuna.meridian.protocol.pb.MeridianMessages.BodyCommand;
import dev.kizuna.meridian.server.BodyActivityHost;
import dev.kizuna.meridian.server.BodyHealthHost;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

/** 宿主桥的装配校验（云端审查 C2 L7）。 */
public class HealingBridgeTest {
    @Test
    public void missingActivityHostIsAnAssemblyError() {
        // 伤势的能力修正必须经活动宿主提交；没有活动宿主跟没有健康宿主一样，是装配错误，启动即报。
        BodyHealthHost unbound = request -> respond(request, HealthHostResponse.newBuilder().setUnbound(true));
        assertThrows(IllegalArgumentException.class, () -> new HealingBridge(List.of(unbound), List.of()));
    }

    @Test
    public void healingGoesThroughTheObjectEntryWithTheSameResult() {
        // 宿主覆写了对象入口时，治疗提交走它、不再编字节；回来的身体和只认字节入口的宿主一样。
        BodyActivityHost noActivity = (caller, payload) -> {
            throw new AssertionError("治疗不该走活动宿主");
        };
        BodyHealthHost bytesHost = HealingBridgeTest::healingHost;
        var handled = new int[1];
        BodyHealthHost objectHost = new BodyHealthHost() {
            public byte[] exchange(byte[] payload) {
                if (!HealthHostProtobuf.decodeRequest(payload).hasInspect()) {
                    throw new AssertionError("治疗走了字节入口");
                }
                return healingHost(payload);
            }

            public HealthHostResponse handle(HealthHostRequest request) {
                handled[0]++;
                return bytesHost.handle(request);
            }
        };
        var byBytes = heal(new HealingBridge(List.of(bytesHost), List.of(noActivity)));
        var byObject = heal(new HealingBridge(List.of(objectHost), List.of(noActivity)));
        assertEquals(1, handled[0]);
        assertEquals(byBytes, byObject);
        assertEquals(body().getRevision() + 1, byObject.getRevision());
    }

    private static dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot heal(HealingBridge bridge) {
        var binding = bridge.inspect("subject").orElseThrow();
        var treatment = HealingRules.distribute(binding.body(), 10);
        return bridge.apply(binding, BodyCommand.newBuilder().setHealBody(treatment));
    }

    private static byte[] healingHost(byte[] payload) {
        // 读取回原身体；治疗回同一具身体、版本进一格（桥只核身份和版本来源，不看治疗内容）。
        var request = HealthHostProtobuf.decodeRequest(payload);
        if (request.hasEffect()) {
            if (request.getEffect().getBodyCommand().getExpectedRevision() != body().getRevision()) {
                throw new AssertionError("治疗没带读取时的版本");
            }
            return respond(payload, HealthHostResponse.newBuilder()
                    .setBody(body().toBuilder().setRevision(body().getRevision() + 1)));
        }
        return respond(payload, HealthHostResponse.newBuilder().setBody(body()));
    }

    private static dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot body() {
        // 两部位、一处带伤，治疗方案才有可分配的剂量。
        var head = new Anatomy.PartId("head");
        var arm = new Anatomy.PartId("arm");
        var structure = new BodyStructure(List.of(new Anatomy.PartDefinition(head, "头", 40),
                new Anatomy.PartDefinition(arm, "臂", 60)), List.of(), List.of(), List.of(), List.of());
        return BodyProtobuf.toMessage(new BodySnapshot(BodySnapshot.CURRENT_SCHEMA_VERSION, new BodyId("healed"),
                new BodyTemplate.Reference(new DefinitionId("test:body"), 1), structure, Realm.WANDERING_QI,
                List.of(new AnatomyState.Part(head, 40), new AnatomyState.Part(arm, 25)), List.of(), List.of(),
                List.of(), List.of(), new VitalityState(0, 1000, 0, false),
                new TimeCursor(new DefinitionId("test:world"), "epoch", 0), 3));
    }

    private static byte[] respond(byte[] payload, HealthHostResponse.Builder response) {
        var request = HealthHostProtobuf.decodeRequest(payload);
        return HealthHostProtobuf.encodeResponse(response.setProtocolVersion(1)
                .setRequestId(request.getRequestId()).build());
    }
}
