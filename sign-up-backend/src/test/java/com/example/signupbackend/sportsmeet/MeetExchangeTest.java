package com.example.signupbackend.sportsmeet;
import org.boyue.exchange.MeetExchange;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
class MeetExchangeTest {
    @Test void exportsThirteenCollegesWithBothRelaysAndLeadingZeroNumbers()throws Exception{
        var base=MeetRoster.university();List<MeetExchange.Student> ss=new ArrayList<>();List<MeetExchange.Entry> es=new ArrayList<>();List<MeetExchange.Relay> rs=new ArrayList<>();
        for(int college=1;college<=13;college++)for(String gender:List.of("男","女")){List<String> ids=new ArrayList<>();String prefix=gender.equals("男")?"M-":"F-";for(int i=0;i<4;i++){String id=college+prefix+i;ids.add(id);ss.add(new MeetExchange.Student(id,"学生"+i,gender,String.format("%03d",college)+prefix+i,""+college,"学院"+college));es.add(new MeetExchange.Entry(id,prefix+(i<3?"100M":"200M")));}rs.add(new MeetExchange.Relay(college+prefix+"r1",""+college,prefix+"4X100",ids));rs.add(new MeetExchange.Relay(college+prefix+"r2",""+college,prefix+"4X400",ids));}
        var projects=base.projects().stream().map(p->new MeetExchange.Project(p.id(),p.code(),p.name(),p.gender(),p.kind(),"UNIVERSITY")).toList();var doc=new MeetExchange("integration-university-13",1,"13学院联调","2026-09-13T00:00:00+08:00",projects,ss,es,rs);byte[] data=doc.write();assertEquals(doc,MeetExchange.read(new ByteArrayInputStream(data)));assertEquals(104,ss.size());assertEquals(52,rs.size());
        String output=System.getProperty("sports.exchange.fixture");if(output!=null)Files.write(Path.of(output),data);
    }
    @Test void explicitCollegeSheetOverridesStudentRowOrderAndLegacyFilesRemainReadable() throws Exception {
        var a=new MeetExchange.Student("a","学生甲","男","001","10","甲学院");
        var b=new MeetExchange.Student("b","学生乙","男","002","20","乙学院");
        var doc=new MeetExchange("order-test",1,"顺序测试","2026-10-21T00:00:00+08:00",List.of(),List.of(a,b),List.of(),List.of());
        try(var book=org.apache.poi.ss.usermodel.WorkbookFactory.create(new ByteArrayInputStream(doc.write()))) {
            var order=book.getSheet("学院顺序");
            order.getRow(1).getCell(0).setCellValue("20");order.getRow(1).getCell(1).setCellValue("乙学院");
            order.getRow(2).getCell(0).setCellValue("10");order.getRow(2).getCell(1).setCellValue("甲学院");
            var out=new ByteArrayOutputStream();book.write(out);
            assertEquals(List.of(b,a),MeetExchange.read(new ByteArrayInputStream(out.toByteArray())).students());
            order.getRow(2).getCell(0).setCellValue("20");out=new ByteArrayOutputStream();book.write(out);
            byte[] invalid=out.toByteArray();assertThrows(IllegalArgumentException.class,()->MeetExchange.read(new ByteArrayInputStream(invalid)));
            book.removeSheetAt(book.getSheetIndex("学院顺序"));out=new ByteArrayOutputStream();book.write(out);
            assertEquals(List.of(a,b),MeetExchange.read(new ByteArrayInputStream(out.toByteArray())).students());
        }
    }

    @Test void verifiesAndRepairsSuppliedCollegeOrderWithoutChangingParticipants() throws Exception {
        String review=System.getProperty("sports.order.review"), exchange=System.getProperty("sports.order.exchange"), output=System.getProperty("sports.order.output");
        org.junit.jupiter.api.Assumptions.assumeTrue(review!=null && exchange!=null && output!=null);
        MeetExchange doc;try(var in=Files.newInputStream(Path.of(exchange))){doc=MeetExchange.read(in);}
        Map<String,String> ids=new HashMap<>();doc.students().forEach(student->ids.put(student.unitName(),student.unitId()));
        List<String> order=new ArrayList<>();int total=0;
        try(var book=org.apache.poi.ss.usermodel.WorkbookFactory.create(Files.newInputStream(Path.of(review)))) {
            var summary=book.getSheet("学院汇总");
            for(int i=5;i<=summary.getLastRowNum();i++) {
                var row=summary.getRow(i);String name=row.getCell(1).getStringCellValue();
                if("合计".equals(name))continue;
                assertTrue(ids.containsKey(name),name);order.add(ids.get(name));total+=(int)row.getCell(2).getNumericCellValue();
            }
            var detail=book.getSheet("学生报名明细");Set<String> reviewStudents=new HashSet<>();
            for(int i=5;i<=detail.getLastRowNum();i++) {
                var row=detail.getRow(i);reviewStudents.add(row.getCell(1).getStringCellValue()+"|"+row.getCell(3).getStringCellValue()+"|"+row.getCell(2).getStringCellValue());
            }
            assertEquals(reviewStudents,new HashSet<>(doc.students().stream().map(student->student.unitName()+"|"+student.studentNo()+"|"+student.name()).toList()));
        }
        assertEquals(doc.students().size(),total);assertEquals(ids.size(),order.size());
        byte[] corrected=doc.write(order);var parsed=MeetExchange.read(new ByteArrayInputStream(corrected));
        assertEquals(order,parsed.students().stream().map(MeetExchange.Student::unitId).distinct().toList());
        assertEquals(new HashSet<>(doc.students()),new HashSet<>(parsed.students()));
        assertEquals(doc.entries(),parsed.entries());assertEquals(new HashSet<>(doc.relays()),new HashSet<>(parsed.relays()));
        Files.write(Path.of(output),corrected);
    }

}
