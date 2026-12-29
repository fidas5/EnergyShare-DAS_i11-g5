import { useState, useEffect, useRef } from 'react'
import { Send, Sparkles } from 'lucide-react'
import { api, session, login, explain } from './api'
import { useData } from './data'
import { Head, State, Add, Edit } from './ui'
import { remove } from './forms'

export default function Assistant({ open, version }) {
  const [id, select] = useState(null)
  const [count, reload] = useState(0)
  const [text, write] = useState('')
  const [error, fail] = useState('')
  const [busy, wait] = useState(false)
  const [page, setPage] = useState(1)
  const [part, setPart] = useState(1)
  const url = 'ai/conversations'
  const list = useData(url + '?limit=20&page=' + page, count + version)
  const history = useData(id ? url + '/' + id + '?limit=100&page=' + part : null, count + version)
  const box = useRef(null)
  useEffect(() => {
    if (box.current) box.current.scrollTop = box.current.scrollHeight
  }, [history.data, busy])
  function change(value) {
    select(value)
    write('')
    fail('')
    setPart(1)
  }
  async function send(e) {
    e.preventDefault()
    if (!text.trim() || busy) return
    if (session.preview) return login()
    wait(true)
    fail('')
    try {
      const answer = await api('ai/chat', 'post', {
        question: text.trim(),
        lang: 'fr',
        ...(id ? { conversation_id: id } : {}),
      })
      change(answer.conversation_id)
      setPage(1)
      reload((n) => n + 1)
    } catch (e) {
      fail(explain(e))
    } finally {
      wait(false)
    }
  }
  return (
    <>
      <Head title="Assistant IA" sub="Posez vos questions sur l’énergie et le marché local.">
        <Add
          onClick={() => {
            if (!busy) change(null)
          }}
        >
          Nouvelle discussion
        </Add>
      </Head>
      <section className="chat panel">
        <div className="threads">
          <h3>Discussions</h3>
          <State query={list}>
            {(r) => (
              <>
                {!r.conversations.length && <p>Aucune discussion</p>}
                {r.conversations.map((c) => (
                  <div className="line" key={c.id}>
                    <button
                      className={c.id === id ? 'active' : 'plain'}
                      disabled={busy}
                      onClick={() => change(c.id)}
                    >
                      {c.title}
                    </button>
                    {!busy && (
                      <Edit
                        onEdit={() =>
                          open({
                            title: 'Renommer',
                            method: 'patch',
                            url: url + '/' + c.id,
                            initial: c,
                            fields: [['title', 'Titre']],
                          })
                        }
                        onDelete={() =>
                          open({
                            ...remove(url + '/' + c.id, 'Supprimer cette discussion ?'),
                            after: () => {
                              if (id === c.id) change(null)
                              setPage(1)
                            },
                          })
                        }
                      />
                    )}
                  </div>
                ))}
                {page > 1 && (
                  <button className="plain" onClick={() => setPage(page - 1)}>
                    Précédent
                  </button>
                )}
                {r.pagination?.has_next && (
                  <button className="plain" onClick={() => setPage(page + 1)}>
                    Suivant
                  </button>
                )}
              </>
            )}
          </State>
        </div>
        <div className="messages">
          <div ref={box} aria-live="polite">
            <State query={history}>
              {(r) =>
                r ? (
                  <>
                    {part > 1 && (
                      <button className="plain" onClick={() => setPart(part - 1)}>
                        Page précédente
                      </button>
                    )}
                    {r.messages.map((m) => (
                      <p key={m.id} className={'bubble ' + m.role}>
                        {m.content}
                      </p>
                    ))}
                    {r.pagination.has_next && (
                      <button className="plain" onClick={() => setPart(part + 1)}>
                        Page suivante
                      </button>
                    )}
                  </>
                ) : (
                  <div className="intro">
                    <Sparkles />
                    <h2>Comment puis-je vous aider ?</h2>
                    {[
                      'Quel est mon surplus énergétique ?',
                      'Quelles sont les offres à Tunis ?',
                      'Comment réduire ma consommation ?',
                    ].map((q) => (
                      <button key={q} className="light" onClick={() => write(q)}>
                        {q}
                      </button>
                    ))}
                  </div>
                )
              }
            </State>
            {busy && (
              <>
                <p className="bubble user">{text}</p>
                <p>Réponse en préparation…</p>
              </>
            )}
          </div>
          {error && <p role="alert">{error}</p>}
          <form className="line" onSubmit={send}>
            <input
              placeholder="Votre question…"
              aria-label="Votre question"
              required
              value={text}
              disabled={busy}
              onChange={(e) => write(e.target.value)}
            />
            <button disabled={busy || !text.trim()} aria-label="Envoyer">
              <Send />
            </button>
          </form>
        </div>
      </section>
    </>
  )
}
