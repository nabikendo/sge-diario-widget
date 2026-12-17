import { createContext, useContext } from 'react';

/** Ações sobre uma turma usadas pelo menu do botão direito dos cartões (o App fornece). */
export const AcoesTurma = createContext({ abrirDetalhe: null, abrirSge: null, lancar: null });
export const useAcoesTurma = () => useContext(AcoesTurma);
