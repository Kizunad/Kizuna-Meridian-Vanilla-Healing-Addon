package dev.kizuna.meridian.healing.test;

import dev.kizuna.meridian.healing.HealingBridge;
import dev.kizuna.meridian.protocol.HealthHostProtobuf;
import dev.kizuna.meridian.protocol.MeridianProtocol;
import dev.kizuna.meridian.protocol.pb.HealthHostMessages.HealthHostRequest;
import dev.kizuna.meridian.protocol.pb.HealthHostMessages.HealthHostResponse;
import dev.kizuna.meridian.server.BodyActivityHost;
import dev.kizuna.meridian.server.BodyHealthHost;
import dev.kizuna.meridian.technique.fabric.testing.TestPlayers;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.LoggerFactory;

/**
 * 归属查询改走宿主进程内入口（BODY-INSPECT-ROLLOUT，orch 12-17）：同一刻经进程内查到的归属和身体，
 * 必须和经字节入口挨个问全部宿主查到的一样；顺带量两种读法每次的耗时，打进日志的「HEALREAD-BENCH」行，只看数不卡快慢。
 */
public final class HealingInspectGameTest {
    private static final int TIMEOUT = 200;
    /** 等类人宿主给刚入世的生物建好身体。 */
    private static final int SETTLE_TICKS = 20;
    private static final int WARMUP = 20;
    private static final int READS = 100;

    @GameTest(maxTicks = TIMEOUT)
    public void inspectMatchesTheByteRoundTripOfTheSameTick(GameTestHelper context) {
        List<LivingEntity> subjects = new ArrayList<>();
        subjects.add(context.spawn(EntityTypes.VILLAGER, 1, 2, 1));
        subjects.add(context.spawn(EntityTypes.ZOMBIE, 3, 2, 1));
        subjects.add(context.spawn(EntityTypes.PILLAGER, 5, 2, 1));
        subjects.add(context.spawn(EntityTypes.COW, 1, 2, 5));
        subjects.add(TestPlayers.detached(context.getLevel(), "healing_inspect"));
        var hosts = FabricLoader.getInstance().getEntrypoints("meridian_health_host", BodyHealthHost.class);
        var bridge = new HealingBridge(hosts,
                FabricLoader.getInstance().getEntrypoints("meridian_activity_host", BodyActivityHost.class));
        context.startSequence()
                .thenIdle(SETTLE_TICKS)
                .thenExecute(() -> {
                    int claimed = 0;
                    var log = new StringBuilder();
                    for (LivingEntity subject : subjects) {
                        String id = subject.getStringUUID();
                        String name = subject.getType().toShortString();
                        String directFailure = null;
                        String bytesFailure = null;
                        java.util.Optional<HealingBridge.Binding> direct = java.util.Optional.empty();
                        java.util.Optional<ByteBinding> bytes = java.util.Optional.empty();
                        try {
                            direct = bridge.inspect(id);
                        } catch (RuntimeException failure) {
                            directFailure = failure.getMessage();
                        }
                        try {
                            bytes = byteRoundTrip(hosts, id);
                        } catch (RuntimeException failure) {
                            bytesFailure = failure.getMessage();
                        }
                        // 宿主拒绝也要两种读法一致：同拒或同不拒（拒绝码各自的写法不同，只比是否拒绝）。
                        context.assertTrue((directFailure == null) == (bytesFailure == null),
                                name + "：进程内" + (directFailure == null ? "没拒绝" : "拒绝 " + directFailure)
                                        + "，字节入口" + (bytesFailure == null ? "没拒绝" : "拒绝 " + bytesFailure));
                        if (directFailure != null) {
                            log.append(' ').append(name).append(" 两种都拒绝;");
                            continue;
                        }
                        context.assertTrue(direct.isPresent() == bytes.isPresent(),
                                name + "：进程内" + (direct.isPresent() ? "认领" : "未认领") + "，字节入口"
                                        + (bytes.isPresent() ? "认领" : "未认领"));
                        if (direct.isEmpty()) {
                            continue;
                        }
                        claimed++;
                        context.assertTrue(direct.get().host() == bytes.get().host(), name + "：两种读法认领的宿主不同");
                        context.assertTrue(direct.get().body().equals(bytes.get().body().getBody()),
                                name + "：进程内和字节往返读到的身体不一样：修订号 " + direct.get().body().getRevision()
                                        + " / " + bytes.get().body().getBody().getRevision());
                        log.append(' ').append(name).append(bench(bridge, hosts, id));
                    }
                    context.assertTrue(claimed > 0, "没有任何宿主认领场上的生物或玩家，对照不成立");
                    LoggerFactory.getLogger("meridian_healing_test").info("HEALREAD-BENCH claimed={}{}", claimed, log);
                    subjects.forEach(subject -> subject.discard());
                })
                .thenSucceed();
    }

    private record ByteBinding(BodyHealthHost host, HealthHostResponse body) { }

    /** 改前的读法：每个宿主打一份 INSPECT 请求字节，解回包，宿主拒绝就抛，未绑定就跳过。 */
    private static java.util.Optional<ByteBinding> byteRoundTrip(List<BodyHealthHost> hosts, String subjectId) {
        String requestId = UUID.randomUUID().toString();
        byte[] payload = HealthHostProtobuf.encodeRequest(HealthHostRequest.newBuilder()
                .setProtocolVersion(MeridianProtocol.VERSION).setRequestId(requestId)
                .setSubjectId(subjectId).setInspect(true).build());
        ByteBinding found = null;
        for (BodyHealthHost host : hosts) {
            HealthHostResponse response = HealthHostProtobuf.decodeResponse(host.exchange(payload));
            if (!response.getRequestId().equals(requestId) || response.hasFailure()) {
                throw new IllegalStateException(response.hasFailure() ? response.getFailure().getCode().name() : "请求号不符");
            }
            if (response.hasUnbound()) {
                continue;
            }
            found = new ByteBinding(host, response);
        }
        return java.util.Optional.ofNullable(found);
    }

    private static String bench(HealingBridge bridge, List<BodyHealthHost> hosts, String subjectId) {
        for (int index = 0; index < WARMUP; index++) {
            bridge.inspect(subjectId);
            byteRoundTrip(hosts, subjectId);
        }
        long[] direct = new long[READS];
        long[] bytes = new long[READS];
        for (int index = 0; index < READS; index++) {
            long start = System.nanoTime();
            bridge.inspect(subjectId);
            direct[index] = System.nanoTime() - start;
            start = System.nanoTime();
            byteRoundTrip(hosts, subjectId);
            bytes[index] = System.nanoTime() - start;
        }
        return " inspect[ms] median=" + ms(direct, 50) + " p90=" + ms(direct, 90)
                + " bytes[ms] median=" + ms(bytes, 50) + " p90=" + ms(bytes, 90) + ";";
    }

    private static String ms(long[] nanos, int percentile) {
        long[] sorted = nanos.clone();
        Arrays.sort(sorted);
        return String.format("%.3f", sorted[Math.min(sorted.length - 1, sorted.length * percentile / 100)] / 1e6);
    }
}
