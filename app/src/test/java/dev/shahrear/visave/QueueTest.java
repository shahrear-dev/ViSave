package dev.shahrear.visave;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;

public class QueueTest {
    Entry item(String title,int priority){
        Entry e=new Entry();
        e.url=e.title=title;e.priority=priority;
        e.choices.add(new Entry.Choice("Auto","",-1));
        return e;
    }
    @Test public void orderCapsPauseAndPersist()throws Exception{
        Ledger.State s=new Ledger.State();
        Entry a=item("a",1),b=item("b",1),c=item("c",0),d=item("d",2);
        Collections.addAll(s.rows,a,b,d,c);s.order();
        assertNull(s.next());
        assertTrue(s.duplicate(item("a",0)));
        assertTrue(s.move(b.id,a.id));
        assertFalse(s.move(d.id,c.id));
        s.running=true;
        assertSame(c,s.next());
        c.status=Entry.ACTIVE;
        assertSame(b,s.next());
        b.status=Entry.ACTIVE;
        assertNull(s.next());
        assertFalse(s.move(b.id,a.id));
        c.status=Entry.DONE;
        s.paused=true;assertNull(s.next());
        ObjectMapper mapper=new ObjectMapper();
        Ledger.State copy=mapper.readValue(mapper.writeValueAsString(s),Ledger.State.class);
        assertTrue(copy.paused);
        copy.paused=false;
        assertEquals(a.id,copy.next().id);
        assertEquals(b.id,copy.rows.get(1).id);
    }
    @Test public void separateMp3ChoicePersists()throws Exception{
        Entry video=item("example",1),audio=item("example",1);
        audio.audioOnly=true;
        assertFalse(video.same(audio));
        audio.choices.add(new Entry.Choice("Original","234",203));
        ObjectMapper mapper=new ObjectMapper();
        Entry restored=mapper.readValue(mapper.writeValueAsString(audio),Entry.class);
        assertTrue(restored.audioOnly);
        restored.choice=1;
        assertTrue(audio.same(restored));
    }
    @Test public void libraryFilters(){
        Entry a=item("Flower",1),b=item("Test",1);b.site="Facebook";a.finished=10;b.size=500;
        List<Entry> files=Arrays.asList(a,b);
        assertEquals(Arrays.asList(a),LibraryPage.results(files,"FLOW","All",0));
        assertEquals(Arrays.asList(b),LibraryPage.results(files,"","Facebook",0));
        for(int i=0;i<4;i++)assertSame(i==0||i==3?a:b,LibraryPage.results(files,"","All",i).get(0));
    }
}
