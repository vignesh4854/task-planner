import { useStore, setStatus } from '../store';
import { getItemsForDate, fromMin, today, wantsRemind } from '../logic';

// Small popup shown when an alarm rings: today's alarms at a glance, the ringing one highlighted.
// "Will do it" = marked done, "Not now" = marked not done.
export default function AlarmPopup({ ringing, onAnswer, onSilence }) {
  const state = useStore();
  const date = ringing[0]?.date || today();
  const isRinging = (taskId) => ringing.some((r) => r.taskId === taskId && r.date === date);
  const rows = getItemsForDate(state, date)
    .filter((it) => it.slot && wantsRemind(it.task, it.entry))
    .sort((a, b) => a.slot.start - b.slot.start);
  const current = ringing[0];
  const extra = ringing.filter((r) => !rows.some((it) => it.task.id === r.taskId));

  const answer = (r, status) => {
    if (r.taskId) setStatus(r.date || date, r.taskId, status);
    onAnswer(r);
  };

  return (
    <div className="ring" role="dialog" aria-label="Alarm">
      <div className="alarm-pop">
        <div className="alarm-head">⏰ <b>Alarm</b>{ringing.length > 1 && <span className="muted sm"> · {ringing.length} ringing</span>}</div>

        {[...ringing].map((r) => (
          <div key={r.taskId + r.title} className="alarm-now">
            <h2>{r.title}</h2>
            <p>{r.body}</p>
            <div className="alarm-btns">
              <button className="btn" onClick={() => answer(r, 'done')}>✓ Will do it</button>
              <button className="btn ghost-b" onClick={() => answer(r, 'undone')}>Not now</button>
            </div>
          </div>
        ))}

        {(rows.length > 0 || extra.length > 0) && (
          <>
            <div className="muted sm" style={{ marginTop: 10 }}>Today's alarms</div>
            <div className="alarm-list">
              {rows.map((it) => (
                <div key={it.task.id} className={'alarm-row' + (isRinging(it.task.id) ? ' now' : '') + (it.status === 'done' ? ' dn' : '')}>
                  <span className="t">{fromMin(it.slot.start)}</span>
                  <span className="n">{it.task.title}</span>
                  <span className="s">{it.status === 'done' ? '✓' : it.status === 'undone' ? '✕' : it.status === 'cheat' ? '🍰' : isRinging(it.task.id) ? '🔔' : ''}</span>
                </div>
              ))}
            </div>
          </>
        )}
        <button className="linkbtn" onClick={onSilence}>Silence only</button>
      </div>
    </div>
  );
}
