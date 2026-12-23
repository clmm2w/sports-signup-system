package com.example.signupbackend.sportsmeet;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.example.signupbackend.sportsmeet.MeetRoster.*;
class MeetRosterTest {
    private MeetRoster roster(int size) {
        List<Student> students=new ArrayList<>();List<Entry> entries=new ArrayList<>();
        var projects=university().projects();var individual=projects.stream().filter(p->p.gender().equals("男")&&p.kind().equals("individual")).toList();
        for(int i=0;i<size;i++){students.add(new Student("s"+i,"同名学生","男",String.format("%05d",i),1L));entries.add(new Entry("s"+i,individual.get(i%12).id()));}
        return new MeetRoster(new Config(30,2,3,1),List.of(1L),projects,students,entries,List.of());
    }
    @Test void templateHasFourteenProjectsPerGender(){assertEquals(28,university().projects().size());assertEquals(4,university().projects().stream().filter(p->p.kind().equals("relay")).count());}
    @Test void thirtyActiveStudentsAllowedButThirtyOneRejected(){assertDoesNotThrow(()->roster(30).validate());assertThrows(IllegalArgumentException.class,()->roster(31).validate());}
    @Test void rosterOnlyStudentsDoNotConsumeQuota(){var r=roster(31);assertDoesNotThrow(()->new MeetRoster(r.config(),r.unitIds(),r.projects(),r.students(),List.of(),List.of()).validate());}
    @Test void twoIndividualPlusBothRelaysAllowed(){var r=roster(4);var entries=new ArrayList<>(r.entries());entries.add(new Entry("s0","M-200M"));var relays=List.of(new Relay("r1",1L,"M-4X100",List.of("s0","s1","s2","s3")),new Relay("r2",1L,"M-4X400",List.of("s0","s1","s2","s3")));assertDoesNotThrow(()->new MeetRoster(r.config(),r.unitIds(),r.projects(),r.students(),entries,relays).validate());entries.add(new Entry("s0","M-400M"));assertThrows(IllegalArgumentException.class,()->new MeetRoster(r.config(),r.unitIds(),r.projects(),r.students(),entries,relays).validate());}
    @Test void perProjectQuotaAndGenderAreIndependent(){var r=roster(4);List<Entry> es=List.of(new Entry("s0","M-100M"),new Entry("s1","M-100M"),new Entry("s2","M-100M"),new Entry("s3","M-100M"));assertThrows(IllegalArgumentException.class,()->new MeetRoster(r.config(),r.unitIds(),r.projects(),r.students(),es,List.of()).validate());List<Student> ss=new ArrayList<>(r.students());ss.set(3,new Student("s3","同名学生","女","00003",1L));var both=new ArrayList<>(es);both.set(3,new Entry("s3","F-100M"));assertDoesNotThrow(()->new MeetRoster(r.config(),r.unitIds(),r.projects(),ss,both,List.of()).validate());}
    @Test void duplicateStudentNumberAndRelayMembersRejected(){var r=roster(4);List<Student> ss=new ArrayList<>(r.students());ss.set(3,new Student("s3","其他学生","男","00000",1L));assertThrows(IllegalArgumentException.class,()->new MeetRoster(r.config(),r.unitIds(),r.projects(),ss,r.entries(),List.of()).validate());for(var ids:List.of(List.of("s0","s1","s2"),List.of("s0","s1","s2","s2")))assertThrows(IllegalArgumentException.class,()->new MeetRoster(r.config(),r.unitIds(),r.projects(),r.students(),r.entries(),List.of(new Relay("r",1L,"M-4X100",ids))).validate());}
    @Test void mixedCollegeAndGenderRelayRejected(){var r=roster(4);var relay=List.of(new Relay("r",1L,"M-4X100",List.of("s0","s1","s2","s3")));for(var replacement:List.of(new Student("s3","同学","男","00003",2L),new Student("s3","同学","女","00003",1L))){var ss=new ArrayList<>(r.students());ss.set(3,replacement);assertThrows(IllegalArgumentException.class,()->new MeetRoster(r.config(),List.of(1L,2L),r.projects(),ss,List.of(),relay).validate());}}
}
