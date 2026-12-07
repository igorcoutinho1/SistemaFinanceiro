package br.com.financeiropro.app;

import java.util.HashSet;
import java.util.Set;

/** Foreground lifecycle and worker reservations share one lock. No financial data here. */
final class NativeSyncGate {
    private final Set<Object> visible=new HashSet<>(),busy=new HashSet<>();
    private boolean background;
    private long epoch;
    synchronized long enter(Object owner){visible.add(owner);return epoch;}
    synchronized void leave(Object owner){visible.remove(owner);}
    synchronized void busy(Object owner,boolean value){if(value)busy.add(owner);else busy.remove(owner);}
    synchronized void remove(Object owner){visible.remove(owner);busy.remove(owner);}
    synchronized boolean beginBackground(){
        if(background||!visible.isEmpty()||!busy.isEmpty())return false;
        background=true;epoch++;return true;
    }
    synchronized void endBackground(){background=false;}
}
