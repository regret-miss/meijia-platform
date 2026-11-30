package org.ruoyi.nail.experience;

import com.fasterxml.jackson.databind.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/** Vendor payloads and temporary download URLs stay inside the provider adapter. */
@Component @RequiredArgsConstructor
public class TripoProvider {
    private static final String BASE="https://api.tripo3d.ai/v2/openapi";
    private final ExperienceConfiguration.Properties config;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    public String submit(byte[] image) throws Exception {
        if(!config.isTripoEnabled())throw new IOException("TRIPO_DISABLED");
        String boundary="nail-"+UUID.randomUUID();
        var body=new ByteArrayOutputStream();
        body.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"nail.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(image);body.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        String token=call("/upload/sts","multipart/form-data; boundary="+boundary,body.toByteArray()).path("image_token").asText();
        if(token.isBlank())throw new IOException("TRIPO_UPLOAD_FAILED");
        byte[] payload=json.writeValueAsBytes(Map.of("type","image_to_model","model_version",config.getTripoModelVersion(),
            "file",Map.of("type","png","file_token",token),"face_limit",12000,"texture",true,"pbr",true,"texture_quality","standard","export_uv",true));
        String task=call("/task","application/json",payload).path("task_id").asText();
        if(!task.matches("[a-zA-Z0-9-]{1,100}"))throw new IOException("TRIPO_SUBMIT_UNCERTAIN");return task;
    }
    public JsonNode query(String id) throws Exception {if(!id.matches("[a-zA-Z0-9-]{1,100}"))throw new IOException("INVALID_PROVIDER_ID");return call("/task/"+id,null,null);}
    private JsonNode call(String path,String contentType,byte[] bytes) throws Exception {
        var builder=HttpRequest.newBuilder(URI.create(BASE+path)).timeout(Duration.ofSeconds(30)).header("Authorization","Bearer "+config.getTripoApiKey());
        if(bytes!=null)builder.header("Content-Type",contentType).POST(HttpRequest.BodyPublishers.ofByteArray(bytes));
        var response=http.send(builder.build(),HttpResponse.BodyHandlers.ofInputStream());
        try(var stream=response.body()) {
            if(response.statusCode()!=200)throw new IOException(response.statusCode()==429?"TRIPO_RATE_LIMITED":"TRIPO_UNAVAILABLE");
            byte[] raw=stream.readNBytes(1048577);if(raw.length>1048576)throw new IOException("TRIPO_RESPONSE_TOO_LARGE");
            JsonNode root=json.readTree(raw);if(root.path("code").asInt(-1)!=0)throw new IOException("TRIPO_REQUEST_FAILED");return root.path("data");
        }
    }
    public byte[] download(JsonNode task) throws Exception {
        JsonNode output=task.path("output");String url=output.path("pbr_model").asText();if(url.isBlank())url=output.path("model").asText();
        URI uri=URI.create(url);
        if(!"https".equals(uri.getScheme()) || uri.getUserInfo()!=null || uri.getHost()==null || (uri.getPort()!=-1&&uri.getPort()!=443)
            || config.getDownloadHosts().stream().noneMatch(host->uri.getHost().equalsIgnoreCase(host)))throw new IOException("TRIPO_DOWNLOAD_HOST_REJECTED");
        for(InetAddress ip:InetAddress.getAllByName(uri.getHost()))if(ip.isAnyLocalAddress()||ip.isLoopbackAddress()||ip.isLinkLocalAddress()||ip.isSiteLocalAddress()||ip.isMulticastAddress())throw new IOException("TRIPO_DOWNLOAD_HOST_REJECTED");
        var response=http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30)).GET().build(),HttpResponse.BodyHandlers.ofInputStream());
        try(var stream=response.body()) {
            if(response.statusCode()!=200)throw new IOException("TRIPO_DOWNLOAD_RETRY");
            byte[] bytes=stream.readNBytes(15728641);if(bytes.length>15728640)throw new IOException("TRIPO_ASSET_TOO_LARGE");return bytes;
        }
    }
}
