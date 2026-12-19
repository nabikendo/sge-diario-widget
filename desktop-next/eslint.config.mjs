// Corretor automático do app de computador (interface, processo principal, testes e scripts).
// Roda com `npm run lint`. Os dados copiados do Android e o motor de vidro (vendor) ficam de fora.
import js from '@eslint/js';
import globals from 'globals';
import react from 'eslint-plugin-react';
import reactHooks from 'eslint-plugin-react-hooks';

export default [
  {
    ignores: [
      'dist/**',
      'release-dist/**',
      'node_modules/**',
      'electron/dados/**',
      'src/components/liquid-glass/**',
    ],
  },
  js.configs.recommended,
  {
    // Variáveis descartadas de propósito (ex.: tirar um campo com `{ campo, ...resto }`) não contam como sobra.
    rules: {
      'no-unused-vars': ['error', { argsIgnorePattern: '^_', varsIgnorePattern: '^_', ignoreRestSiblings: true }],
    },
  },
  {
    // Interface (React): roda no navegador, usa módulos ES e JSX.
    files: ['src/**/*.{js,jsx,mjs}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: { ...globals.browser },
      parserOptions: { ecmaFeatures: { jsx: true } },
    },
    plugins: { react, 'react-hooks': reactHooks },
    rules: {
      // Componentes usados em JSX contam como "usados" (sem isto o ESLint os marca como sobra).
      'react/jsx-uses-vars': 'error',
      'react-hooks/rules-of-hooks': 'error',
      'react-hooks/exhaustive-deps': 'warn',
    },
  },
  {
    // Processo principal, testes e scripts em CommonJS.
    files: ['electron/**/*.js', 'tests/**/*.js', 'scripts/**/*.js'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'commonjs',
      globals: { ...globals.node },
    },
  },
  {
    // Módulos ES fora da interface (ex.: escolaVisao.mjs) e testes E2E.
    // Os testes E2E rodam código dentro do navegador (page.evaluate), por isso também têm os nomes do navegador.
    files: ['electron/**/*.mjs', 'tests/**/*.mjs', 'scripts/**/*.mjs'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: { ...globals.node, ...globals.browser },
    },
  },
];
