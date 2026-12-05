import { useState, useEffect, useRef } from 'react';
import { Capacitor } from '@capacitor/core';
import TasksPage from './pages/TasksPage';
import CalendarPage from './pages/CalendarPage';
import TrackerPage from './pages/TrackerPage';
import AlarmPopup from './components/AlarmPopup';
import { getState, useStore } from './store';
import { setupNotifications, scheduleAll } from './notify';
import { startAlarm, stopAlarm } from './alarm';
import { AlarmSound } from './sounds';
import { today, getItemsForDate, wantsRemind, fromMin, effectiveSound } from './logic';

export default function App() {
  const [tab, setTab] = useState('tasks');
  const [ring, setRing] = useState(null);
  const lockedRef = useRef(false);
  useStore();

  useEffect(() => {
    setupNotifications().then(() => scheduleAll(getState()));
    // Native alarms ring from a service; show the popup while any are ringing
    let poll;
    if (AlarmSound) {
      poll = setInterval(async () => {
        try {
          const r = await AlarmSound.getRinging();
          lockedRef.current = !!r.locked;
          const items = r.items || [];
          setRing((cur) => {
            const same = cur && cur.length === items.length && cur.every((c, i) => c.taskId === items[i].taskId && c.title === items[i].title);
            return items.length ? (same ? cur : items) : cur && cur.length ? null : cur;
          });
        } catch {}
      }, 1000);
    }
    // Web preview: check every 10s
    const iv = setInterval(() => {
      if (Capacitor.isNativePlatform()) return;
      const now = new Date();
      const min = now.getHours() * 60 + now.getMinutes();
      for (const it of getItemsForDate(getState(), today())) {
        if (!it.slot || it.slot.start !== min || !wantsRemind(it.task, it.entry) || it.status === 'done' || it.status === 'cheat') continue;
        const key = `fired|${today()}|${it.task.id}|${min}`;
        if (sessionStorage.getItem(key)) continue;
        sessionStorage.setItem(key, '1');
        setRing([{ taskId: it.task.id, date: today(), title: it.task.title, body: `${fromMin(it.slot.start)}–${fromMin(it.slot.end)}` }]);
        const snd = effectiveSound(it.task, getState().settings);
        startAlarm(snd?.path);
      }
    }, 10000);
    return () => {
      clearInterval(iv);
      clearInterval(poll);
    };
  }, []);

  const silence = () => {
    if (AlarmSound) AlarmSound.stopAlarm().catch(() => {});
    stopAlarm();
    setRing(null);
  };
  const answer = async (r) => {
    stopAlarm();
    const rest = (ring || []).filter((x) => x !== r);
    setRing(rest.length ? rest : null);
    if (AlarmSound) {
      try {
        await AlarmSound.resolveAlarm({ taskId: r.taskId || '', date: r.date || '' });
        if (!rest.length && lockedRef.current) AlarmSound.finishAlarm();
      } catch {}
    }
  };

  return (
    <div className="app">
      <main>
        {tab === 'tasks' && <TasksPage />}
        {tab === 'calendar' && <CalendarPage />}
        {tab === 'tracker' && <TrackerPage />}
      </main>
      <nav>
        {[
          ['tasks', '📝', 'Tasks'],
          ['calendar', '📅', 'Calendar'],
          ['tracker', '📈', 'Tracker'],
        ].map(([k, i, l]) => (
          <button key={k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>
            <span>{i}</span>
            {l}
          </button>
        ))}
      </nav>
      {ring && ring.length > 0 && <AlarmPopup ringing={ring} onAnswer={answer} onSilence={silence} />}
    </div>
  );
}
