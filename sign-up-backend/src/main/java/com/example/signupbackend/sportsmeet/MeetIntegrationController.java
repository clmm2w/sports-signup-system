package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.utils.AuthUserResolver;
import com.example.signupbackend.utils.Response;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class MeetIntegrationController {
    private final MeetIntegrationService service;
    private final AuthUserResolver auth;
    public MeetIntegrationController(MeetIntegrationService service, AuthUserResolver auth){this.service=service;this.auth=auth;}
    @GetMapping("/event/{eventId}/sports-meet/integration")
    public Response<MeetIntegrationService.LinkState> state(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false) String token){return Response.success(service.linkState(eventId,auth.resolve(token)));}
    @PostMapping("/event/{eventId}/sports-meet/integration/code")
    public Response<MeetIntegrationService.LinkCode> code(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false) String token){return Response.success(service.issueCode(eventId,auth.resolve(token)));}
    @PostMapping("/event/{eventId}/sports-meet/integration/preview")
    public Response<Map<String,Object>> preview(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false) String token,@RequestBody MeetIntegrationService.PreviewRequest request){return Response.success(service.preview(eventId,auth.resolve(token),request));}
    @PostMapping("/event/{eventId}/sports-meet/integration/commit")
    public Response<Map<String,Object>> commit(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false) String token,@RequestBody MeetIntegrationService.CommitRequest request){return Response.success(service.commit(eventId,auth.resolve(token),request));}
    @GetMapping("/event/{eventId}/sports-meet/public/{section}")
    public Response<Map<String,Object>> publicData(@PathVariable Long eventId,@PathVariable String section,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="30") int pageSize){return Response.success(service.publicData(eventId,section,page,pageSize));}
    @PostMapping("/integration/sports-meet/inspect")
    public Response<MeetIntegrationService.Claimed> inspect(@RequestBody MeetIntegrationService.Claim request,@RequestHeader(value="X-Integration-Key",required=false) String key){return Response.success(service.inspect(request,key));}
    @PostMapping("/integration/sports-meet/confirm")
    public Response<MeetIntegrationService.Claimed> confirm(@RequestBody MeetIntegrationService.Claim request,@RequestHeader(value="X-Integration-Key",required=false) String key){return Response.success(service.confirm(request,key));}
    @PostMapping("/integration/sports-meet/abort")
    public Response<MeetIntegrationService.Claimed> abort(@RequestBody MeetIntegrationService.Claim request,@RequestHeader(value="X-Integration-Key",required=false) String key){return Response.success(service.abort(request,key));}
    @PostMapping("/integration/sports-meet/claim")
    public Response<MeetIntegrationService.Claimed> claim(@RequestBody MeetIntegrationService.Claim request,@RequestHeader(value="X-Integration-Key",required=false) String key){return Response.success(service.claim(request,key));}
}
