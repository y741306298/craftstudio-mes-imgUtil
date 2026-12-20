package com.craftstudio.imgutil.infra.persistence;

import com.craftstudio.imgutil.domain.graphics.CallbackConfig;
import com.craftstudio.imgutil.domain.task.*;
import com.craftstudio.imgutil.infra.config.GraphicsProperties;
import org.springframework.stereotype.Repository;
import org.springframework.context.annotation.DependsOn;
import tools.jackson.databind.json.JsonMapper;
import java.nio.file.*;
import java.util.Optional;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;

@Repository
@DependsOn("dataDirectoryLock")
public class FileCallbackRepository implements CallbackRepository {
    private final Path root;
    private final JsonMapper mapper;
    // 文件是持久化依据。只在启动时重建一次待投递索引，正常调度不再遍历历史目录。
    private record Schedule(long due, int attempts) {}
    private final LinkedHashMap<String, Schedule> pending = new LinkedHashMap<>();
    private final HashMap<String, Schedule> claimed = new HashMap<>();
    public FileCallbackRepository(GraphicsProperties properties,JsonMapper mapper)throws Exception{
        root=Path.of(properties.dataDirectory()).toAbsolutePath().resolve("callbacks");Files.createDirectories(root);this.mapper=mapper;
        try (var files = Files.newDirectoryStream(root, "*.json")) {
            for (Path path : files) index(mapper.readValue(path.toFile(), CallbackDelivery.class));
        }
    }
    private Path path(String id){if(id==null||!id.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,79}"))throw new IllegalArgumentException("回调任务编号无效");return root.resolve(id+".json");}
    @Override public synchronized void register(String id,CallbackConfig config){if(find(id).isEmpty())save(CallbackDelivery.pending(id,config));}
    @Override public Optional<CallbackDelivery> find(String id){Path path=path(id);if(!Files.exists(path))return Optional.empty();try{return Optional.of(mapper.readValue(path.toFile(),CallbackDelivery.class));}catch(Exception e){throw new IllegalStateException("读取回调投递记录失败",e);}}
    @Override public synchronized void save(CallbackDelivery delivery){
        Path target=path(delivery.taskId()),temporary=root.resolve(delivery.taskId()+".tmp");
        try{mapper.writeValue(temporary.toFile(),delivery);Files.move(temporary,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);index(delivery);}catch(Exception e){throw new IllegalStateException("保存回调投递记录失败",e);}
    }
    @Override public synchronized void delete(String id){try{Files.deleteIfExists(path(id));pending.remove(id);claimed.remove(id);}catch(Exception e){throw new IllegalStateException("清理回调记录失败",e);}}
    private void index(CallbackDelivery delivery) {
        claimed.remove(delivery.taskId());
        if ("PENDING".equals(delivery.status())) pending.put(delivery.taskId(),
                new Schedule(delivery.nextAttemptAt(), delivery.attempts()));
        else pending.remove(delivery.taskId());
    }

    @Override
    public synchronized List<String> claimDue(int limit, int maxRetries) {
        long now = System.currentTimeMillis();
        List<String> ids = new ArrayList<>();
        var it = pending.entrySet().iterator();
        while (it.hasNext() && ids.size() < limit) {
            var entry = it.next();
            if (entry.getValue().due() <= now || entry.getValue().attempts() > maxRetries) {
                claimed.put(entry.getKey(), entry.getValue());
                ids.add(entry.getKey());
                it.remove();
            }
        }
        return ids;
    }

    @Override
    public synchronized void release(String id) {
        Schedule schedule = claimed.remove(id);
        if (schedule != null) pending.put(id, schedule);
    }

    @Override
    public synchronized int pendingCount() {
        return pending.size() + claimed.size();
    }
}
