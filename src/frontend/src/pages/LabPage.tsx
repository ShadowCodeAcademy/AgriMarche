import { useState } from 'react';
import { api } from '../api';
import type { BenchReport, LabReport, OrderRaceReport } from '../types';

export default function LabPage() {
  const [naive, setNaive] = useState<LabReport | null>(null);
  const [safe, setSafe] = useState<LabReport | null>(null);
  const [race, setRace] = useState<OrderRaceReport | null>(null);
  const [bench, setBench] = useState<BenchReport | null>(null);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');

  const run = async (label: string, action: () => Promise<void>) => {
    setBusy(label);
    setError('');
    try {
      await action();
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy('');
    }
  };

  return (
    <div className="page">
      <div className="panel-head">
        <h1>Laboratoire</h1>
        <span className="muted">Expériences E5 (concurrence) et E8 (index)</span>
      </div>
      <p className="lead">
        Ces boutons exécutent les mêmes expériences que <code>scripts/demo.sh</code>, directement sur la base
        en cours. Les valeurs affichées sont mesurées en direct.
      </p>
      {error && <p className="alert">{error}</p>}

      <section className="panel">
        <h2>E5 · Le dernier sac</h2>
        <p className="muted">
          Vingt acheteurs commandent simultanément l'unique sac restant. En mode « lecture puis écriture »,
          plusieurs ventes passent ; avec une mise à jour conditionnelle atomique, une seule.
        </p>
        <div className="btn-row">
          <button
            className="btn"
            disabled={busy !== ''}
            onClick={() => run('naive', async () => setNaive(await api.labConcurrency('naive', 20)))}
          >
            {busy === 'naive' ? 'Exécution…' : 'Lancer la version naïve'}
          </button>
          <button
            className="btn btn-primary"
            disabled={busy !== ''}
            onClick={() => run('safe', async () => setSafe(await api.labConcurrency('safe', 20)))}
          >
            {busy === 'safe' ? 'Exécution…' : 'Lancer la version corrigée'}
          </button>
        </div>

        <div className="two-col">
          {naive && (
            <article className="result result-danger">
              <h3>Lecture puis écriture</h3>
              <p>
                {naive.successfulOrders} ventes pour {naive.initialStock} sac · stock final {naive.remainingStock}
              </p>
              <strong>{naive.oversold ? 'Survente démontrée' : 'Pas de survente cette fois'}</strong>
              <p className="muted small">{naive.explanation}</p>
              <p className="muted small">{naive.durationMs} ms</p>
            </article>
          )}
          {safe && (
            <article className="result result-ok">
              <h3>Mise à jour conditionnelle</h3>
              <p>
                {safe.successfulOrders} vente(s) confirmée(s), {safe.failedOrders} refus · stock final{' '}
                {safe.remainingStock}
              </p>
              <strong>{safe.oversold ? 'Survente détectée' : 'Aucune survente'}</strong>
              <p className="muted small">{safe.explanation}</p>
              <p className="muted small">{safe.durationMs} ms</p>
            </article>
          )}
        </div>

        <div className="btn-row">
          <button
            className="btn"
            disabled={busy !== ''}
            onClick={() => run('race', async () => setRace(await api.labOrderRace(8)))}
          >
            {busy === 'race' ? 'Exécution…' : 'Tester avec de vraies commandes (panier Redis + transaction)'}
          </button>
        </div>
        {race && (
          <article className="result">
            <h3>Bout en bout</h3>
            <p>
              {race.confirmedOrders} commande(s) confirmée(s), {race.rejectedOrders} refusée(s) · stock final{' '}
              {race.remainingStock} · {race.durationMs} ms
            </p>
            <strong>{race.conclusion}</strong>
            {race.orderIds.length > 0 && (
              <p className="muted small">Commande retenue : {race.orderIds.join(', ')}</p>
            )}
          </article>
        )}
      </section>

      <section className="panel">
        <h2>E8 · Requête avant / après index</h2>
        <p className="muted">
          L'index est supprimé, la requête mesurée par <code>explain("executionStats")</code>, puis l'index est
          recréé et la même requête remesurée.
        </p>
        <div className="btn-row">
          <button
            className="btn"
            disabled={busy !== ''}
            onClick={() => run('stock', async () => setBench(await api.bench('stock')))}
          >
            {busy === 'stock' ? 'Mesure…' : 'Mesurer Q5 (stock faible)'}
          </button>
          <button
            className="btn"
            disabled={busy !== ''}
            onClick={() => run('category', async () => setBench(await api.bench('category')))}
          >
            {busy === 'category' ? 'Mesure…' : 'Mesurer Q1 (catégorie + tri prix)'}
          </button>
        </div>

        {bench && (
          <table className="table">
            <thead>
              <tr>
                <th>Mesure</th>
                <th>Documents examinés</th>
                <th>Clés examinées</th>
                <th>Étape</th>
                <th>Index</th>
                <th>Temps</th>
              </tr>
            </thead>
            <tbody>
              {[bench.withoutIndex, bench.withIndex].map((row) => (
                <tr key={row.label}>
                  <td>{row.label}</td>
                  <td>{row.documentsExamined}</td>
                  <td>{row.keysExamined}</td>
                  <td>{row.winningStage}</td>
                  <td>{row.indexUsed ?? '—'}</td>
                  <td>{row.executionTimeMs} ms</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {bench && <p className="muted small">{bench.conclusion}</p>}
      </section>

      <section className="panel">
        <h2>E4 · Expérience de panne</h2>
        <p className="muted">
          Arrêter un membre du jeu de répliques ne se fait pas depuis cette interface : utilisez
          <code> scripts/panne.sh</code>. Le script coupe le primaire pendant un flux d'écritures, mesure le
          délai de réélection et compare les écritures perdues avec <code>w: 1</code> puis{' '}
          <code>w: "majority"</code>.
        </p>
        <pre className="code-block">{`./scripts/panne.sh mongo1 120`}</pre>
      </section>
    </div>
  );
}
