import tseslint from 'typescript-eslint';
import reactHooks from 'eslint-plugin-react-hooks';

// React 18 및 strict TypeScript 프로젝트의 품질 기준. 경고도 verify에서 실패로 처리한다.
export default tseslint.config(
    { ignores: ['dist/**', 'coverage/**', 'node_modules/**', 'docs/**', 'optional-bootstrap/**', 'scripts/qa/**'] },
    ...tseslint.configs.recommended.map(config => ({ ...config, files: ['src/**/*.{ts,tsx}', 'tests/**/*.ts'] })),
    {
        files: ['src/**/*.{ts,tsx}', 'tests/**/*.ts'],
        plugins: { 'react-hooks': reactHooks },
        rules: {
            'react-hooks/rules-of-hooks': 'error',
            'react-hooks/exhaustive-deps': 'error',
            '@typescript-eslint/no-explicit-any': 'error',
            '@typescript-eslint/no-non-null-assertion': 'error',
            '@typescript-eslint/no-unused-vars': ['error', { argsIgnorePattern: '^_', caughtErrorsIgnorePattern: '^_' }],
        },
    },
);
