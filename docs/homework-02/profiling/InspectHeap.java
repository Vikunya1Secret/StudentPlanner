import java.io.File;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import shark.AndroidReferenceMatchers;
import shark.CloseableHeapGraph;
import shark.HeapAnalysis;
import shark.HeapAnalysisSuccess;
import shark.HeapAnalyzer;
import shark.HeapField;
import shark.HeapObject.HeapClass;
import shark.HeapObject.HeapInstance;
import shark.HprofHeapGraph;
import shark.HprofRecordTag;
import shark.MetadataExtractor;

/** Reads the actual HPROF using the Shark libraries shipped with Android Studio. */
class InspectHeap {
    private static final String MAIN_ACTIVITY = "com.klein.studentplanner.MainActivity";

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one HPROF file");
        File dump = new File(args[0]);
        EnumSet<HprofRecordTag> rootTags = EnumSet.of(
                HprofRecordTag.ROOT_JNI_GLOBAL, HprofRecordTag.ROOT_JNI_LOCAL,
                HprofRecordTag.ROOT_JAVA_FRAME, HprofRecordTag.ROOT_NATIVE_STACK,
                HprofRecordTag.ROOT_STICKY_CLASS, HprofRecordTag.ROOT_THREAD_BLOCK,
                HprofRecordTag.ROOT_MONITOR_USED, HprofRecordTag.ROOT_THREAD_OBJECT,
                HprofRecordTag.ROOT_JNI_MONITOR);
        try (CloseableHeapGraph graph = HprofHeapGraph.Companion.openHeapGraph(
                dump, null, rootTags)) {
            HeapClass activityClass = graph.findClassByName(MAIN_ACTIVITY);
            if (activityClass == null) throw new IllegalStateException("MainActivity missing in heap");

            int live = 0;
            Set<Long> destroyed = new LinkedHashSet<>();
            var instances = activityClass.getDirectInstances().iterator();
            while (instances.hasNext()) {
                HeapInstance activity = instances.next();
                HeapField field = activity.readField("android.app.Activity", "mDestroyed");
                if (field == null || field.getValue().getAsBoolean() == null) {
                    throw new IllegalStateException("Cannot read Activity.mDestroyed");
                }
                if (field.getValue().getAsBoolean()) destroyed.add(activity.getObjectId());
                else live++;
            }
            System.out.printf("MainActivity: live=%d destroyed=%d total=%d%n",
                    live, destroyed.size(), live + destroyed.size());
            if (destroyed.isEmpty()) return;

            HeapClass fixture = graph.findClassByName("com.klein.studentplanner.ProfileDemo");
            if (fixture != null) {
                var retained = fixture.readStaticField("retained").getValueAsInstance();
                var elements = retained.readField("java.util.ArrayList", "elementData").getValueAsObjectArray();
                int retainedDestroyed = 0;
                var values = elements.readElements().iterator();
                while (values.hasNext()) {
                    if (destroyed.contains(values.next().getAsNonNullObjectId())) retainedDestroyed++;
                }
                System.out.printf("Destroyed instances directly in ProfileDemo.retained: %d%n", retainedDestroyed);
            }

            HeapAnalysis result = new HeapAnalyzer(step -> {}).analyze(
                    dump, graph, ignored -> destroyed, AndroidReferenceMatchers.Companion.getIgnoredReferencesOnly(), false,
                    List.of(), MetadataExtractor.Companion.getNO_OP());
            if (!(result instanceof HeapAnalysisSuccess success)) {
                throw new IllegalStateException(result.toString());
            }
            System.out.println("Strong reference paths to the destroyed instances:");
            for (var leak : success.getApplicationLeaks()) {
                for (var trace : leak.getLeakTraces()) System.out.println(trace);
            }
            System.out.printf("Destroyed instances without a strong path: %d%n", success.getUnreachableObjects().size());
        }
    }
}
