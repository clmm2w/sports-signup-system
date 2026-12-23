package com.example.signupbackend.sportsmeet;

import com.example.signupbackend.utils.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/event/{eventId}/sports-meet")
public class MeetController {
    private final MeetService service; private final AuthUserResolver auth;
    public MeetController(MeetService service,AuthUserResolver auth){this.service=service;this.auth=auth;}
    @GetMapping
    public Response<MeetService.View> read(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false)String token,@RequestParam(required=false)Long unitId){return Response.success(service.readUnit(eventId,auth.resolve(token),unitId));}
    @PutMapping
    public Response<MeetService.View> save(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false)String token,@RequestBody MeetService.Save request){return Response.success(service.save(eventId,auth.resolve(token),request));}
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false)String token,@RequestParam long revision)throws Exception {
        var v=service.exportView(eventId,auth.resolve(token),revision);
        var file=MeetExchangeFactory.fromApprovedView(v);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, exportDisposition(v, "编排系统文件")).contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(file.write(v.roster().unitIds().stream().map(String::valueOf).toList()));
    }

    @GetMapping("/export-review")
    public ResponseEntity<byte[]> exportReview(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false)String token,@RequestParam long revision)throws Exception {
        var view = service.exportView(eventId, auth.resolve(token), revision);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, exportDisposition(view, "核对名单"))
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(MeetReviewExport.write(view));
    }

    private static String exportDisposition(MeetService.View view, String kind) {
        String name = Objects.toString(view.event().getName(), "")
                .replaceAll("[<>:\"/\\\\|?*\\x00-\\x1f\\x7f]", "_").trim().replaceAll("[. ]+$", "");
        if (name.isBlank()) name = "运动会";
        return ContentDisposition.attachment().filename(name + "-" + kind + "-v" + view.revision() + ".xlsx", StandardCharsets.UTF_8).build().toString();
    }

    @PutMapping("/units/{unitId}")
    public Response<MeetService.View> saveUnit(@PathVariable Long eventId,@PathVariable Long unitId,@RequestHeader(value="Authorization",required=false)String token,@RequestBody MeetService.Save request){return Response.success(service.saveUnit(eventId,unitId,auth.resolve(token),request));}
    @PostMapping("/units/{unitId}/submit")
    public Response<MeetService.View> submit(@PathVariable Long eventId,@PathVariable Long unitId,@RequestHeader(value="Authorization",required=false)String token,@RequestBody MeetService.Action request){return Response.success(service.action(eventId,unitId,auth.resolve(token),request,"submit"));}
    @PostMapping("/units/{unitId}/withdraw")
    public Response<MeetService.View> withdraw(@PathVariable Long eventId,@PathVariable Long unitId,@RequestHeader(value="Authorization",required=false)String token,@RequestBody MeetService.Action request){return Response.success(service.action(eventId,unitId,auth.resolve(token),request,"withdraw"));}
    @PostMapping("/review")
    public Response<MeetService.View> review(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false)String token,@RequestBody MeetService.Batch request){return Response.success(service.review(eventId,auth.resolve(token),request));}
    @GetMapping("/units/{unitId}/history")
    public Response<List<MeetStore.Audit>> history(@PathVariable Long eventId,@PathVariable Long unitId,@RequestHeader(value="Authorization",required=false)String token){return Response.success(service.history(eventId,unitId,auth.resolve(token)));}
    @GetMapping("/export-preview")
    public Response<MeetService.ExportPreview> preview(@PathVariable Long eventId,@RequestHeader(value="Authorization",required=false)String token){return Response.success(service.exportPreview(eventId,auth.resolve(token)));}
}
