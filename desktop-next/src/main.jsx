import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import LimiteDeErro from './components/LimiteDeErro';
import './styles.css';
import { sge } from './lib/sge';
import { aplicarTema, aplicarPaleta } from './lib/tema';

// No app do Mac a barra de título é integrada (titleBarStyle 'hiddenInset'): o CSS reserva o espaço dos botões da janela.
if (window.sgeDesktop && /Mac/i.test(navigator.platform)) document.documentElement.classList.add('mac');

sge.obterConfig().then((c) => { aplicarTema(c.tema); aplicarPaleta(c.paleta); }).catch(() => {});

createRoot(document.getElementById('root')).render(<StrictMode><LimiteDeErro><App /></LimiteDeErro></StrictMode>);
