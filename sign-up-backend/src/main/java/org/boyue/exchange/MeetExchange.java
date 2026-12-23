package org.boyue.exchange;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.*;
import java.util.*;

/** Version 1 interchange contract, mirrored in the registration and arrangement repositories. */
public record MeetExchange(String sourceId, long revision, String meetName, String exportedAt,
                           List<Project> projects, List<Student> students, List<Entry> entries, List<Relay> relays) {
    public record Project(String id,String code,String name,String gender,String kind,String group) {}
    public record Student(String id,String name,String gender,String studentNo,String unitId,String unitName) {}
    public record Entry(String studentId,String projectId) {}
    public record Relay(String id,String unitId,String projectId,List<String> members) {}
    public byte[] write() throws IOException {
        return write(students.stream().map(Student::unitId).distinct().toList());
    }
    /** Explicit college order; old readers can still use the ordered student sheet. */
    public byte[] write(List<String> collegeOrder) throws IOException {
        Map<String,String> names=new LinkedHashMap<>();students.forEach(s->names.put(s.unitId(),s.unitName()));
        var activeOrder=collegeOrder.stream().filter(names::containsKey).toList();
        check(new HashSet<>(activeOrder).size()==activeOrder.size() && new HashSet<>(activeOrder).equals(names.keySet()),"学院顺序与学生名单不一致");
        Map<String,Integer> rank=new HashMap<>();for(int i=0;i<activeOrder.size();i++)rank.put(activeOrder.get(i),i);
        try(var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
            Sheet meta=sheet(book,"交接信息","格式版本","来源赛事","名单版本","赛事名称","导出时间");
            row(meta,"1",sourceId,""+revision,meetName,exportedAt);
            Sheet ps=sheet(book,"项目","项目标识","标准代码","项目名称","性别","报名类型","组别");
            for(var p:projects) row(ps,p.id,p.code,p.name,p.gender,p.kind,p.group);
            Sheet ss=sheet(book,"学生","学生标识","姓名","性别","学号","学院标识","学院");
            for(var s:students.stream().sorted(Comparator.comparingInt((Student x)->rank.get(x.unitId()))).toList()) row(ss,s.id,s.name,s.gender,s.studentNo,s.unitId,s.unitName);
            Sheet es=sheet(book,"个人报名","学生标识","项目标识"); for(var e:entries) row(es,e.studentId,e.projectId);
            Sheet rs=sheet(book,"接力名单","接力队标识","学院标识","项目标识","学生标识");
            for(var r:relays.stream().sorted(Comparator.comparingInt(x->rank.get(x.unitId()))).toList()) for(String member:r.members) row(rs,r.id,r.unitId,r.projectId,member);
            Sheet colleges=sheet(book,"学院顺序","学院标识","学院");
            for(String id:activeOrder)row(colleges,id,names.get(id));
            book.write(out); return out.toByteArray();
        }
    }
    public static MeetExchange read(InputStream input) throws IOException {
        try(var book=WorkbookFactory.create(input)) {
            var meta=readRows(book,"交接信息","格式版本","来源赛事","名单版本","赛事名称","导出时间");
            check(meta.size()==1 && meta.get(0).get(0).equals("1"),"不支持的交接文件版本"); var m=meta.get(0);
            List<Project> ps=new ArrayList<>(); for(var r:readRows(book,"项目","项目标识","标准代码","项目名称","性别","报名类型","组别")) ps.add(new Project(r.get(0),r.get(1),r.get(2),r.get(3),r.get(4),r.get(5)));
            List<Student> ss=new ArrayList<>(); for(var r:readRows(book,"学生","学生标识","姓名","性别","学号","学院标识","学院")) ss.add(new Student(r.get(0),r.get(1),r.get(2),r.get(3),r.get(4),r.get(5)));
            if(book.getSheet("学院顺序")!=null) {
                var order=readRows(book,"学院顺序","学院标识","学院");
                Map<String,Integer> rank=new HashMap<>();Map<String,String> names=new HashMap<>();
                for(var item:order){check(rank.put(item.get(0),rank.size())==null,"学院顺序含重复学院");names.put(item.get(0),item.get(1));}
                check(rank.keySet().equals(new HashSet<>(ss.stream().map(Student::unitId).toList())),"学院顺序与学生名单不一致");
                for(var student:ss)check(Objects.equals(names.get(student.unitId()),student.unitName()),"学院顺序与学生学院名称不一致");
                ss.sort(Comparator.comparingInt((Student x)->rank.get(x.unitId())));
            }
            List<Entry> es=new ArrayList<>(); for(var r:readRows(book,"个人报名","学生标识","项目标识")) es.add(new Entry(r.get(0),r.get(1)));
            Map<String,Relay> rs=new LinkedHashMap<>();
            for(var r:readRows(book,"接力名单","接力队标识","学院标识","项目标识","学生标识")) {
                Relay team=rs.computeIfAbsent(r.get(0),id->new Relay(id,r.get(1),r.get(2),new ArrayList<>()));
                check(team.unitId.equals(r.get(1)) && team.projectId.equals(r.get(2)),"接力队关系不一致："+team.id); team.members.add(r.get(3));
            }
            long revision; try{revision=Long.parseLong(m.get(2));}catch(NumberFormatException e){throw new IllegalArgumentException("名单版本无效");}
            check(revision>=0,"名单版本无效");
            return new MeetExchange(m.get(1),revision,m.get(3),m.get(4),ps,ss,es,new ArrayList<>(rs.values()));
        }
    }
    private static List<List<String>> readRows(Workbook book,String name,String...headers) {
        Sheet s=book.getSheet(name); check(s!=null && s.getRow(0)!=null,"缺少工作表："+name);
        for(int c=0;c<headers.length;c++) check(headers[c].equals(value(s.getRow(0).getCell(c))),name+"表头不正确："+headers[c]);
        check(s.getLastRowNum()<=50000,"工作表过大："+name); List<List<String>> result=new ArrayList<>();
        for(int i=1;i<=s.getLastRowNum();i++) {
            Row row=s.getRow(i); if(row==null)continue;
            List<String> values=new ArrayList<>(); boolean empty=true;
            for(int c=0;c<headers.length;c++) {String v=value(row.getCell(c));values.add(v);if(!v.isBlank())empty=false;}
            if(empty)continue;
            for(int c=0;c<values.size();c++)check(!values.get(c).isBlank() && values.get(c).length()<=200,name+"第"+(i+1)+"行："+headers[c]+"为空或过长");
            result.add(values);
        }
        return result;
    }
    private static String value(Cell cell) {if(cell==null)return "";check(cell.getCellType()==CellType.STRING || cell.getCellType()==CellType.BLANK,"交接文件单元格必须为文本，请重新导出，不要修改学号格式");return cell.getStringCellValue();}
    private static Sheet sheet(Workbook b,String name,String...headers) {Sheet s=b.createSheet(name);row(s,headers);s.createFreezePane(0,1);for(int i=0;i<headers.length;i++)s.setColumnWidth(i,24*256);return s;}
    private static void row(Sheet s,String...values) {Row r=s.createRow(s.getPhysicalNumberOfRows());for(int i=0;i<values.length;i++)r.createCell(i,CellType.STRING).setCellValue(values[i]);}
    public static void check(boolean valid,String message) {if(!valid)throw new IllegalArgumentException(message);}
}
