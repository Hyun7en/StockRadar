import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

// vitest globals를 켜지 않아서 testing-library가 자동 정리를 못 한다
afterEach(() => cleanup())
