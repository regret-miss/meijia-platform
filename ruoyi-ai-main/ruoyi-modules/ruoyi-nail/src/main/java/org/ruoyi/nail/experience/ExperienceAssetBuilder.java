package org.ruoyi.nail.experience;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.oss.factory.OssFactory;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.ruoyi.nail.experience.ExperienceTypes.*;

@Component @RequiredArgsConstructor
public class ExperienceAssetBuilder {
    private final ExperienceConfiguration.Properties config;
    private final CreationMediaStorage media;
    private final ObjectMapper json;
    private final ExperienceRepository repo;
    public byte[] source(Task task) {
        byte[] bytes=media.readResult(task.getSourceKey(),10485760);
        if(!ExperienceService.digest(bytes).equals(task.getSourceSha256()))throw new IllegalStateException("SOURCE_INTEGRITY_FAILED");return bytes;
    }
    public Asset build(Task task,String kind,byte[] bytes) throws Exception {
        Path dir=Files.createTempDirectory("nail-experience-");
        List<String> uploaded=new ArrayList<>();
        try {
            Create c=json.readValue(task.getConfigJson(),Create.class);String id=UUID.randomUUID().toString();
            if("TRIPO_HERO".equals(kind)) {
                // Preserve the vendor result immediately, before expensive optimization or review.
                String key="tenant/"+task.getTenantId()+"/experience/"+task.getId()+"/"+id+"/original.glb";
                String stored=OssFactory.instance().upload(new ByteArrayInputStream(bytes),key,(long)bytes.length,"model/gltf-binary").getFilename();
                repo.artifact(task,"TRIPO_ORIGINAL",stored,bytes);
            }
            Path input=dir.resolve("source"),request=dir.resolve("request.json"),output=dir.resolve("out");Files.write(input,bytes);
            json.writeValue(request.toFile(),workerRequest(c,kind,input,output));
            Process process=new ProcessBuilder(config.getNodeExecutable(),Path.of(config.getWorkerScript()).toAbsolutePath().toString(),request.toString())
                .redirectOutput(dir.resolve("stdout.log").toFile()).redirectError(dir.resolve("stderr.log").toFile()).start();
            if(!process.waitFor(180,TimeUnit.SECONDS)) {process.descendants().forEach(ProcessHandle::destroyForcibly);process.destroyForcibly();throw new IOException("WORKER_TIMEOUT");}
            if(process.exitValue()!=0) {
                String failure=Files.readString(dir.resolve("stderr.log")).trim();
                throw new IOException(failure.matches("[A-Z_]{1,64}")?failure:"WORKER_FAILED");
            }
            JsonNode result=json.readTree(output.resolve("manifest.json").toFile());ObjectNode manifest=json.createObjectNode();
            manifest.put("baseModel",c.baseModel().name());manifest.put("modelVersion",kind.equals("TRIPO_HERO")?config.getTripoModelVersion():"nail-base-1.0.0");
            manifest.put("provider",kind.equals("TRIPO_HERO")?"TRIPO":"LOCAL");manifest.put("sourceSha256",task.getSourceSha256());
            for(String file:List.of("height.png","poster.webp")) {
                Path artifact=output.resolve(file);if(!Files.exists(artifact))continue;
                byte[] content=Files.readAllBytes(artifact);String key="tenant/"+task.getTenantId()+"/experience/"+task.getId()+"/"+id+"/"+file;
                String stored=OssFactory.instance().upload(new ByteArrayInputStream(content),key,(long)content.length,file.endsWith("png")?"image/png":"image/webp").getFilename();
                repo.artifact(task,file.startsWith("height")?"HEIGHT_MAP":"POSTER",stored,content);
            }
            for(String tier:List.of("standard","lite")) {
                ObjectNode entry=(ObjectNode)result.path("files").path(tier).deepCopy();
                byte[] asset=Files.readAllBytes(output.resolve(tier+".glb"));
                if(asset.length>(tier.equals("standard")?8388608:3145728)||!ExperienceService.digest(asset).equals(entry.path("sha256").asText()))throw new IOException("ASSET_INTEGRITY_FAILED");
                String key="tenant/"+task.getTenantId()+"/experience/"+task.getId()+"/"+id+"/"+tier+".glb";
                String stored=OssFactory.instance().upload(new ByteArrayInputStream(asset),key,(long)asset.length,"model/gltf-binary").getFilename();uploaded.add(stored);
                entry.remove("file");entry.put("objectKey",stored);manifest.set(tier,entry);
            }
            return new Asset(id,task.getTenantId(),task.getId(),kind,"QUICK_TEXTURED".equals(kind)?"APPROVED":"PENDING",json.writeValueAsString(manifest));
        } catch(Exception e) {
            for(String key:uploaded)try{media.delete(key);}catch(RuntimeException ignored){/* Storage lifecycle expires orphaned attempts. */}
            throw e;
        } finally {
            try(var files=Files.walk(dir)){for(Path file:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}
        }
    }
    ObjectNode workerRequest(Create c,String kind,Path input,Path output) {
        ObjectNode request=json.valueToTree(Map.of("input",input.toString(),"output",output.toString(),"baseModel",c.baseModel().name(),"material",c.material().name(),"kind",kind,"ktx2",config.isKtx2()));
        if(c.sourceRegion()!=null) {
            if(!c.sourceRegion().valid() || "TRIPO_HERO".equals(kind))throw new IllegalArgumentException("INVALID_SOURCE_REGION");
            request.set("sourceRegion",json.valueToTree(c.sourceRegion()));
        }
        return request;
    }
}
