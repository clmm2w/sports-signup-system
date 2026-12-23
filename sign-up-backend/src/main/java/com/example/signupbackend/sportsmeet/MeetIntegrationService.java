package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.entity.Event;
import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.EventMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.http.MediaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.boyue.exchange.MeetExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class MeetIntegrationService {
    private static final String RESULT_PERSON_HEADER = "X-Sports-Meet-Result-Person";
    private record AssistantResultFilters(String project, String person) {}

    private final MeetIntegrationStore store;
    private final MeetStore meets;
    private final MeetService service;
    private final EventMapper events;
    private final ObjectMapper json = new ObjectMapper();
    private final SecureRandom random = new SecureRandom();
    private final String key;
    private final String baseUrl;
    private final RestClient http;
    private final RestClient assistantHttp;
    private final RestClient assistantPageHttp;

    public MeetIntegrationService(MeetIntegrationStore store, MeetStore meets, MeetService service, EventMapper events,
                                  @Value("${app.sports-meet.integration-key:${SPORTS_MEET_INTEGRATION_KEY:}}") String key,
                                  @Value("${app.sports-meet.track-base-url:${SPORTS_MEET_TRACK_BASE_URL:}}") String baseUrl) {
        this.store=store; this.meets=meets; this.service=service; this.events=events;
        this.key=key; this.baseUrl=baseUrl;
        var factory=new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5)); factory.setReadTimeout(Duration.ofSeconds(30));
        this.http=RestClient.builder().requestFactory(factory).build();
        var assistantFactory = new SimpleClientHttpRequestFactory();
        assistantFactory.setConnectTimeout(Duration.ofSeconds(2));
        assistantFactory.setReadTimeout(Duration.ofSeconds(4));
        this.assistantHttp = RestClient.builder().requestFactory(assistantFactory).build();
        var assistantPageFactory = new SimpleClientHttpRequestFactory();
        assistantPageFactory.setConnectTimeout(Duration.ofMillis(500));
        assistantPageFactory.setReadTimeout(Duration.ofSeconds(1));
        this.assistantPageHttp = RestClient.builder().requestFactory(assistantPageFactory).build();
    }
    public record LinkState(boolean linked, boolean pending, Long gameId, Long ownerId) {}
    public record LinkCode(String code, LocalDateTime expiresAt) {}
    public record Claim(String code, Long ownerId, Long gameId) {}
    public record Claimed(Long eventId, String sourceId, String eventName, Long gameId, Long ownerId) {}
    public record PreviewRequest(long revision, Map<String, Long> mapping) {}
    public record CommitRequest(String previewId) {}

    private Event authorized(Long id, User user) {
        Event event=events.findByIdForUpdate(id);
        MeetService.authorize(event,user);
        return event;
    }
    @Transactional
    public LinkState linkState(Long id, User user) {
        authorized(id,user);
        var link=store.link(id);
        return link==null ? new LinkState(false,false,null,null) : new LinkState(link.isConfirmed(),!link.isConfirmed(),link.getTrackGameId(),link.getTrackOwnerId());
    }
    @Transactional
    public LinkCode issueCode(Long id, User user) {
        configured(); authorized(id,user);
        var existing=store.link(id);
        if(existing!=null && existing.isConfirmed()) throw new IllegalArgumentException("赛事已经关联田径编排系统");
        service.read(id,user); // ensure the source UUID exists before issuing a code
        store.invalidateCodes(id);
        byte[] bytes=new byte[24]; random.nextBytes(bytes);
        String code=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var expires=LocalDateTime.now(MeetService.ZONE).plusMinutes(10);
        if(existing==null) store.insertCode(hash(code),id,expires,user.getId());
        else store.insertRecoveryCode(hash(code),id,expires,user.getId(),existing.getTrackOwnerId(),existing.getTrackGameId());
        return new LinkCode(code,expires);
    }
    @Transactional
    public Claimed inspect(Claim request, String suppliedKey) {
        verifyKey(suppliedKey);
        return resolveClaim(request, false, false);
    }
    @Transactional
    public Claimed claim(Claim request, String suppliedKey) {
        verifyKey(suppliedKey);
        return resolveClaim(request, true, false);
    }
    @Transactional
    public Claimed confirm(Claim request, String suppliedKey) {
        verifyKey(suppliedKey);
        return resolveClaim(request, false, true);
    }
    @Transactional
    public Claimed abort(Claim request, String suppliedKey) {
        verifyKey(suppliedKey);
        Claimed claimed=resolveClaim(request,false,false);
        var code=store.lockCode(hash(request.code()));
        var link=store.link(claimed.eventId());
        if(code==null || code.getClaimedAt()==null || link==null || link.isConfirmed()) throw new IllegalArgumentException("只能取消尚未完成的关联");
        if(store.deletePending(claimed.eventId())!=1) throw new IllegalStateException("关联状态已变化，请重试");
        store.deleteCodes(claimed.eventId());
        return claimed;
    }
    private Claimed resolveClaim(Claim request, boolean consume, boolean confirm) {
        if(request==null || request.code()==null || request.code().length()!=32 || request.ownerId()==null || request.ownerId()<=0 || request.gameId()==null || request.gameId()<=0)
            throw new IllegalArgumentException("关联信息不完整");
        String hash=hash(request.code());
        var code=store.lockCode(hash);
        if(code==null) throw new IllegalArgumentException("关联码无效");
        if(code.getClaimedAt()==null && !code.getExpiresAt().isAfter(LocalDateTime.now(MeetService.ZONE))) throw new IllegalArgumentException("关联码已过期");
        Event event=events.findByIdForUpdate(code.getEventId());
        if(event==null || !MeetService.MODE.equals(event.getRegistrationMode())) throw new IllegalArgumentException("赛事不存在");
        var snapshot=meets.find(event.getId());
        if(snapshot==null) throw new IllegalStateException("赛事来源不存在");
        var prior=store.link(event.getId());
        var target=store.target(request.ownerId(),request.gameId());
        if(target!=null && !Objects.equals(target.getEventId(),event.getId())) throw new IllegalArgumentException("田径赛事已关联其他报名赛事");
        if(code.getClaimedAt()!=null) {
            if(!Objects.equals(code.getClaimedOwnerId(),request.ownerId()) || !Objects.equals(code.getClaimedGameId(),request.gameId()) || prior==null
                    || !Objects.equals(prior.getTrackOwnerId(),request.ownerId()) || !Objects.equals(prior.getTrackGameId(),request.gameId()))
                throw new IllegalArgumentException("关联码已使用");
        } else {
            if(confirm) throw new IllegalArgumentException("关联尚未认领");
            if(prior!=null) throw new IllegalArgumentException("赛事已关联田径赛事");
            if(consume) {
                var link=new MeetIntegrationStore.Link(); link.setEventId(event.getId()); link.setSourceId(snapshot.getSourceId());
                link.setTrackOwnerId(request.ownerId()); link.setTrackGameId(request.gameId());
                store.insertLink(link);
                if(store.claimCode(hash,request.ownerId(),request.gameId())!=1) throw new IllegalStateException("关联码已使用");
            }
        }
        if(confirm && !prior.isConfirmed() && store.confirm(event.getId())!=1) throw new IllegalStateException("关联确认失败");
        return new Claimed(event.getId(),snapshot.getSourceId(),event.getName(),request.gameId(),request.ownerId());
    }
    @Transactional
    public Map<String,Object> preview(Long id, User user, PreviewRequest request) {
        authorized(id,user);
        var link=requireLink(id);
        if(request==null) throw new IllegalArgumentException("缺少同步预览请求");
        var view=service.exportView(id,user,request.revision());
        MeetExchange document=MeetExchangeFactory.fromApprovedView(view);
        Map<String,Long> mapping=request.mapping()==null ? Map.of() : Map.copyOf(request.mapping());
        JsonNode remote=post(link,"preview",Map.of("sourceId",link.getSourceId(),"document",document,"mapping",mapping));
        String token=remote.path("token").asText("");
        if(token.isBlank()) throw new IllegalStateException("田径系统预览响应缺少令牌");
        var saved=new MeetIntegrationStore.Preview(); saved.setEventId(id); saved.setPreviewId(UUID.randomUUID().toString());
        saved.setRevision(view.revision()); saved.setDocumentJson(encode(document)); saved.setMappingJson(encode(mapping));
        saved.setRemoteToken(token); saved.setCreatedBy(user.getId()); saved.setExpiresAt(LocalDateTime.now(MeetService.ZONE).plusMinutes(30));
        store.savePreview(saved);
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("previewId",saved.getPreviewId()); result.put("revision",view.revision()); result.put("preview",asMap(remote));
        return result;
    }
    @Transactional
    public Map<String,Object> commit(Long id, User user, CommitRequest request) {
        authorized(id,user);
        var link=requireLink(id);
        var preview=store.lockPreview(id);
        if(request==null || preview==null || !Objects.equals(preview.getPreviewId(),request.previewId())
                || !Objects.equals(preview.getCreatedBy(),user.getId()) || preview.getExpiresAt().isBefore(LocalDateTime.now(MeetService.ZONE)))
            throw new IllegalArgumentException("同步预览已失效，请重新预览");
        service.exportView(id,user,preview.getRevision()); // event lock remains held throughout remote commit
        try {
            JsonNode document=json.readTree(preview.getDocumentJson());
            JsonNode mapping=json.readTree(preview.getMappingJson());
            return asMap(post(link,"commit",Map.of("sourceId",link.getSourceId(),"document",document,"mapping",mapping,"token",preview.getRemoteToken())));
        } catch (java.io.IOException e) { throw new IllegalStateException("同步快照无法读取",e); }
    }
    public Map<String,Object> publicData(Long id, String section) { return publicData(id,section,1,30); }
    public Map<String,Object> publicData(Long id, String section, int page, int pageSize) {
        return publicData(id, section, page, pageSize, http, null);
    }

    public Map<String,Object> publicDataForAssistant(Long id, String section, int pageSize) {
        return publicData(id, section, 1, pageSize, assistantHttp, null);
    }

    public Map<String,Object> publicResultsForAssistant(Long id, int page, int pageSize, String project, String person) {
        return publicData(id, "results", page, pageSize, page == 1 ? assistantHttp : assistantPageHttp,
                new AssistantResultFilters(project, person));
    }

    private Map<String,Object> publicData(Long id, String section, int page, int pageSize, RestClient client,
                                          AssistantResultFilters filters) {
        if(page<1 || page>1000000 || pageSize<1 || pageSize>100) throw new IllegalArgumentException("分页参数无效");
        if(!Set.of("schedule","results","standings").contains(section)) throw new IllegalArgumentException("查询类型无效");
        Event event=events.findById(id);
        if(event==null || !MeetService.MODE.equals(event.getRegistrationMode()) || !"approved".equals(event.getAuditStatus())) throw new IllegalArgumentException("赛事不存在");
        var link=store.link(id);
        if(link==null || !link.isConfirmed()) return Map.of("status","UNLINKED","items",List.of());
        String suffix = "public/" + section + ("results".equals(section) ? "?page=" + page + "&pageSize=" + pageSize : "");
        if (filters != null) suffix += "&assistant=true&project=" + UriUtils.encodeQueryParam(filters.project(), StandardCharsets.UTF_8);
        JsonNode value = get(client, link, suffix, filters == null ? "" : filters.person());
        String status=value.path("status").asText("");
        if(!Set.of("UNPUBLISHED","AVAILABLE").contains(status) || !value.path("items").isArray()) throw new IllegalStateException("田径系统公开数据格式错误");
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("status",status); result.put("items", "UNPUBLISHED".equals(status) ? List.of() : publicItems(section,value.path("items"), filters != null));
        if("results".equals(section) && "AVAILABLE".equals(status)) {
            if(!value.path("total").isIntegralNumber() || !value.path("page").isIntegralNumber() || !value.path("pageSize").isIntegralNumber()) throw new IllegalStateException("田径系统分页数据格式错误");
            result.put("total",value.path("total").longValue()); result.put("page",value.path("page").intValue()); result.put("pageSize",value.path("pageSize").intValue());
        }
        return result;
    }
    private List<Map<String,Object>> publicItems(String section, JsonNode rows, boolean assistant) {
        List<String> fields=switch(section) {
            case "schedule" -> List.of("eventName","round","group","time","site","pendingQualification");
            case "results" -> assistant
                    ? List.of("eventName","round","group","name","unit","result","rank","roundRank","groupRank","status",
                            "projectId","participantKey","groupType","gender")
                    : List.of("eventName","round","group","name","unit","result","rank","roundRank","groupRank","status");
            case "standings" -> List.of("team","gold","silver","bronze","points");
            default -> throw new IllegalArgumentException("查询类型无效");
        };
        List<Map<String,Object>> result=new ArrayList<>();
        for(JsonNode row:rows) {
            if(!row.isObject()) continue;
            Map<String,Object> item=new LinkedHashMap<>();
            for(String field:fields) if(row.has(field) && row.get(field).isValueNode()) item.put(field,json.convertValue(row.get(field),Object.class));
            if("schedule".equals(section) && row.path("participants").isArray()) {
                List<Map<String,Object>> people=new ArrayList<>();
                for(JsonNode person:row.path("participants")) {
                    Map<String,Object> safe=new LinkedHashMap<>();
                    for(String field:List.of("name","unit","lane")) if(person.has(field) && person.get(field).isValueNode()) safe.put(field,json.convertValue(person.get(field),Object.class));
                    people.add(safe);
                }
                item.put("participants",people);
            }
            result.add(item);
        }
        return result;
    }
    private MeetIntegrationStore.Link requireLink(Long id) { var link=store.link(id); if(link==null || !link.isConfirmed()) throw new IllegalArgumentException("请先完成田径赛事关联"); return link; }
    private void configured() { if(key==null || key.isBlank() || baseUrl==null || baseUrl.isBlank()) throw new IllegalStateException("田径系统对接尚未配置"); }
    private void verifyKey(String supplied) { if(key==null || key.isBlank() || supplied==null || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),supplied.getBytes(StandardCharsets.UTF_8))) throw new SecurityException("对接认证失败"); }
    private String hash(String value) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); } catch(Exception e){throw new IllegalStateException(e);} }
    private String encode(Object value) { try { return json.writeValueAsString(value); } catch(Exception e){throw new IllegalStateException("同步快照无法保存",e);} }
    private String url(MeetIntegrationStore.Link link, String suffix) { configured(); return baseUrl.replaceAll("/+$","")+"/integration/sports-meet/"+link.getTrackOwnerId()+"/"+link.getTrackGameId()+"/"+suffix; }
    private Map<String,Object> asMap(JsonNode node) { return json.convertValue(node,new TypeReference<Map<String,Object>>(){}); }
    private JsonNode post(MeetIntegrationStore.Link link,String suffix,Object body) {
        try {
            String response=http.post().uri(url(link,suffix)).header("X-Integration-Key",key)
                    .contentType(MediaType.APPLICATION_JSON).body(encode(body)).retrieve().body(String.class);
            return unwrap(json.readTree(response));
        } catch (RestClientResponseException e) {
            if(e.getStatusCode().value()==400 || e.getStatusCode().value()==409) throw new IllegalArgumentException("田径系统拒绝同步：名单有冲突或预览已过期，请重新预览并核对");
            throw new IllegalStateException("田径系统请求失败，请稍后重试",e);
        } catch (IllegalStateException e) { throw e; } catch (Exception e) { throw new IllegalStateException("田径系统请求失败，请稍后重试",e); }
    }
    private JsonNode get(RestClient client, MeetIntegrationStore.Link link, String suffix, String person) {
        try {
            var request = client.get().uri(URI.create(url(link,suffix))).header("X-Integration-Key",key);
            if (!person.isEmpty()) request.header(RESULT_PERSON_HEADER, Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(person.getBytes(StandardCharsets.UTF_8)));
            String response = request.retrieve().body(String.class);
            return unwrap(json.readTree(response));
        } catch (IllegalStateException e) { throw e; } catch (Exception e) { throw new IllegalStateException("田径系统暂时不可用，请稍后重试",e); }
    }
    private JsonNode unwrap(JsonNode response) { if(response==null || response.path("code").asInt()!=200 || response.path("data").isMissingNode() || response.path("data").isNull()) throw new IllegalStateException(response==null?"田径系统无响应":response.path("message").asText("田径系统返回错误")); return response.path("data"); }
}
