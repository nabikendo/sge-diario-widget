import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import LimiteDeErro from './components/LimiteDeErro';
import './styles.css';

// No app do Mac a barra de título é integrada (titleBarStyle 'hiddenInset'): o CSS reserva o espaço dos botões da janela.
if (window.sgeDesktop && /Mac/i.test(navigator.platform)) document.documentElement.classList.add('mac');

createRoot(document.getElementById('root')).render(<StrictMode><LimiteDeErro><App /></LimiteDeErro></StrictMode>);
