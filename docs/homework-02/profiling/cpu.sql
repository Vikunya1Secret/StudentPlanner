WITH markers AS (
  SELECT s.id, s.ts, s.dur, s.name, t.utid
  FROM slice s
  JOIN thread_track tt ON tt.id = s.track_id
  JOIN thread t ON t.utid = tt.utid
  JOIN process p ON p.upid = t.upid
  WHERE p.name = 'com.klein.studentplanner' AND t.tid = p.pid AND s.dur > 0
    AND s.name IN ('ProfileDemo.busyOnCreate', 'StudentPlanner.loadAssignments')
), marker_cpu AS (
  SELECT m.id, m.name, m.dur,
         COALESCE(SUM(MIN(m.ts + m.dur, c.ts + c.dur) - MAX(m.ts, c.ts)), 0) AS cpu_ns
  FROM markers m
  LEFT JOIN sched c ON c.utid = m.utid AND c.dur > 0
    AND c.ts < m.ts + m.dur AND c.ts + c.dur > m.ts
  GROUP BY m.id
)
SELECT name AS section, COUNT(*) AS calls, ROUND(SUM(dur) / 1e6, 2) AS wall_ms,
       ROUND(SUM(cpu_ns) / 1e6, 2) AS scheduled_cpu_ms
FROM marker_cpu
GROUP BY name
ORDER BY name;
