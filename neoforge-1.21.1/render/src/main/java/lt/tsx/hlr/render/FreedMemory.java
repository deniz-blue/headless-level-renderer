package lt.tsx.hlr.render;

import com.mojang.logging.LogUtils;
import com.sun.management.HotSpotDiagnosticMXBean;
import java.lang.management.ManagementFactory;
import javax.management.JMException;
import javax.management.ObjectName;
import org.slf4j.Logger;

public final class FreedMemory {
    private static final Logger LOGGER = LogUtils.getLogger();

    private FreedMemory() {
    }

    public static void returnToOperatingSystem() {
        try {
            collectIntoSmallerHeap();
            trimNativeHeap();
        } catch (JMException | RuntimeException | LinkageError e) {
            LOGGER.warn("This Java runtime did not give freed memory back to the system: {}", e.toString());
        }
    }

    public static void returnNativeHeapToOperatingSystem() {
        try {
            trimNativeHeap();
        } catch (JMException | RuntimeException | LinkageError e) {
            LOGGER.warn("This Java runtime did not give freed memory back to the system: {}", e.toString());
        }
    }

    // G1 only uncommits heap on a collection that leaves more of it free than MaxHeapFreeRatio, 70 % unless set.
    private static void collectIntoSmallerHeap() {
        HotSpotDiagnosticMXBean hotSpot = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
        String leastFree = hotSpot.getVMOption("MinHeapFreeRatio").getValue();
        String mostFree = hotSpot.getVMOption("MaxHeapFreeRatio").getValue();
        hotSpot.setVMOption("MinHeapFreeRatio", "0");
        hotSpot.setVMOption("MaxHeapFreeRatio", "20");
        try {
            System.gc();
        } finally {
            hotSpot.setVMOption("MaxHeapFreeRatio", mostFree);
            hotSpot.setVMOption("MinHeapFreeRatio", leastFree);
        }
    }

    // glibc keeps freed blocks in its arenas until it is asked to trim them.
    private static void trimNativeHeap() throws JMException {
        ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"), "systemTrimNativeHeap", null, null);
    }
}
