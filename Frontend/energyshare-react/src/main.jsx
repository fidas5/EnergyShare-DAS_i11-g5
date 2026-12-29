import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import '@fontsource-variable/manrope'
import './index.css'
import App from './App'
import Landing from './Landing'
import { connect, login, session } from './api'

const root = createRoot(document.getElementById('root'))
root.render(<div className="center">Ouverture de votre espace…</div>)
connect()
  .then(() => {
    const demo = session.preview && /^\/demo(\/|$)/.test(location.pathname)
    if (session.preview && !demo) {
      root.render(<Landing />)
      return
    }
    root.render(
      <BrowserRouter basename={demo ? '/demo' : '/'}>
        <App />
      </BrowserRouter>,
    )
  })
  .catch(() => {
    sessionStorage.removeItem('connected')
    root.render(
      <div className="center">
        <h2>Connexion interrompue</h2>
        <p>Vérifiez que Keycloak est disponible.</p>
        <button onClick={login}>Réessayer</button>
        <a href="/">Retour à l’accueil</a>
      </div>,
    )
  })
