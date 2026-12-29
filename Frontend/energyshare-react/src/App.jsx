import { useState, useEffect } from 'react'
import { Routes, Route, NavLink, Link, useLocation } from 'react-router-dom'
import {
  LayoutDashboard,
  House,
  ChartNoAxesCombined,
  Store,
  CalendarCheck2,
  ArrowRightLeft,
  Sparkles,
  ShieldCheck,
  Menu,
  X,
  Bell,
  LogOut,
  LogIn,
  ChevronRight,
  ArrowUpRight,
  Check,
} from 'lucide-react'
import { session, logout, login } from './api'
import { house, useData } from './data'
import { Modal } from './ui'
import Dashboard from './Dashboard'
import { AdminDashboard, AdminReservations } from './Admin'
import { Records, Profile } from './Records'
import Market from './Market'
import Transactions from './Transactions'
import Assistant from './Assistant'
import './App.css'

const memberNavigation = [
  ['/', LayoutDashboard, 'Vue d’ensemble'],
  ['/profil', House, 'Mon foyer'],
  ['/suivi', ChartNoAxesCombined, 'Suivi énergétique'],
  ['/marche', Store, 'Marché local'],
  ['/reservations', CalendarCheck2, 'Réservations'],
  ['/transactions', ArrowRightLeft, 'Transactions'],
  ['/assistant', Sparkles, 'Assistant IA'],
  ['/admin', ShieldCheck, 'Administration'],
]
const adminNavigation = memberNavigation.map(([path, icon, label]) => [
  path,
  icon,
  path === '/profil' ? 'Mon profil' : label,
])
export default function App() {
  const navigation = session.admin ? adminNavigation : memberNavigation
  const [menu, toggle] = useState(false)
  const [modal, open] = useState(null)
  const [version, refresh] = useState(0)
  const [success, notify] = useState(false)
  const { pathname } = useLocation()
  const id = house(session.id)
  const disabled = !session.preview && !session.allowed
  const alerts = useData(!disabled && id ? 'energy/households/' + id + '/alerts' : null, version)
  const unread = alerts.data?.filter((a) => a.status === 'UNREAD').length || 0
  const user = session.preview
    ? 'Foyer démo'
    : [session.name, session.lastName].filter(Boolean).join(' ')
  useEffect(() => {
    if (success) {
      const timer = setTimeout(() => notify(false), 3200)
      return () => clearTimeout(timer)
    }
  }, [success, version])
  useEffect(() => {
    window.scrollTo(0, 0)
    document.title = (navigation.find(([path]) => path === pathname)?.[2] || 'Espace') + ' · EnergyShare'
  }, [pathname, navigation])
  const props = { version, open }
  const forbidden = (
    <section className="panel">
      <h1>Accès refusé</h1>
      <p>Votre compte ne dispose pas du rôle nécessaire.</p>
    </section>
  )
  return (
    <div className="app">
      {menu && <button className="overlay" aria-label="Fermer le menu" onClick={() => toggle(false)} />}
      <aside className={menu ? 'show' : ''}>
        <Link to="/" className="brand" onClick={() => toggle(false)}>
          <img src="/mark.svg" alt="" />
          Energy<span>Share</span>
        </Link>
        <button className="mobile icon close" onClick={() => toggle(false)} aria-label="Fermer">
          <X />
        </button>
        <nav>
          {navigation.map(([path, Icon, label], i) =>
            path === '/admin' && !session.admin ? null : (
              <div key={path}>
                {i === 0 && <small>Mon espace</small>}
                {i === 3 && <small>Échanges</small>}
                {i === 6 && <small>Outils</small>}
                <NavLink to={path} onClick={() => toggle(false)}>
                  <Icon />
                  {label}
                  {i === 6 && <span className="ai">IA</span>}
                </NavLink>
              </div>
            ),
          )}
        </nav>
        <div className="bottom">
          {session.preview ? (
            <div className="sample">
              <b>Mode aperçu</b>
              <p><a href="/">Retour à l’accueil</a></p>
              <button onClick={login}>
                Se connecter <LogIn />
              </button>
            </div>
          ) : (
            <button className="plain" onClick={logout}>
              <LogOut />
              Déconnexion
            </button>
          )}
        </div>
      </aside>
      <div className="workspace">
        <header>
          <button className="mobile icon" onClick={() => toggle(true)} aria-label="Menu">
            <Menu />
          </button>
          <b>{navigation.find(([path]) => path === pathname)?.[2] || 'EnergyShare'}</b>
          <div className="line right">
            {session.preview && (
              <button className="quick" onClick={login}>
                Aperçu · Connexion
              </button>
            )}
            {!session.admin && (
              <Link to="/suivi?vue=alerts" className="bell" aria-label={'Alertes non lues ' + unread}>
                <Bell />
                {unread > 0 && <em />}
              </Link>
            )}
            <Link className="account" to="/profil">
              <i>
                {user
                  .split(' ')
                  .map((s) => s[0])
                  .slice(0, 2)
                  .join('')}
              </i>
              <div>
                <b>{user}</b>
                <small>
                  {session.admin
                    ? 'Administrateur'
                    : session.preview
                      ? 'Profil de démonstration'
                      : 'Membre'}
                </small>
              </div>
              <ChevronRight />
            </Link>
          </div>
        </header>
        <main>
          {session.preview && pathname !== '/' && (
            <div className="notice">
              Aperçu en lecture seule ·{' '}
              <button className="plain" onClick={login}>
                Se connecter <ArrowUpRight />
              </button>
            </div>
          )}
          {disabled ? (
            forbidden
          ) : (
            <Routes>
              <Route path="/" element={session.admin ? <AdminDashboard /> : <Dashboard {...props} />} />
              <Route path="/profil" element={<Profile {...props} />} />
              <Route path="/suivi" element={<Records {...props} />} />
              <Route path="/marche" element={<Market key="market" {...props} />} />
              <Route
                path="/reservations"
                element={
                  session.admin ? (
                    <AdminReservations version={version} />
                  ) : (
                    <Market key="bookings" reservations {...props} />
                  )
                }
              />
              <Route path="/transactions" element={<Transactions {...props} />} />
              <Route path="/assistant" element={<Assistant {...props} />} />
              <Route path="/admin" element={session.admin ? <Records admin {...props} /> : forbidden} />
              <Route path="*" element={<Link to="/">Page introuvable · Retour à l’accueil</Link>} />
            </Routes>
          )}
        </main>
      </div>
      {modal && (
        <Modal
          key={modal.title}
          config={modal}
          close={() => open(null)}
          done={() => {
            open(null)
            refresh((v) => v + 1)
            notify(true)
          }}
        />
      )}
      {success && (
        <div role="status" className="toast">
          <Check /> Opération réussie
        </div>
      )}
    </div>
  )
}
