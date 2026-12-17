"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";

/**
 * ログインは無い。登録と状態変更で同じ人を使うため、ブラウザの localStorage に保持する。
 * 変えた値は次のリクエストから使われ、サーバーにはヘッダーとしてしか残らない。
 */
export const OPERATOR_STORAGE_KEY = "application-ledger.operatorName";

type OperatorValue = {
  name: string;
  setName: (value: string) => void;
  error: string | null;
  setError: (value: string | null) => void;
};

const OperatorContext = createContext<OperatorValue | null>(null);

export function OperatorProvider({ children }: { children: React.ReactNode }) {
  const [name, setNameState] = useState("");
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const stored = localStorage.getItem(OPERATOR_STORAGE_KEY);
    if (stored !== null) {
      setNameState(stored);
    }
  }, []);

  const setName = useCallback((value: string) => {
    setNameState(value);
    localStorage.setItem(OPERATOR_STORAGE_KEY, value);
    setError(null);
  }, []);

  const value = useMemo(
    () => ({ name, setName, error, setError }),
    [name, setName, error],
  );

  return (
    <OperatorContext.Provider value={value}>
      <div className="ledger operator">
        <label htmlFor="operator-name">操作する人</label>
        <input
          id="operator-name"
          name="operatorName"
          value={name}
          autoComplete="name"
          onChange={(event) => setName(event.target.value)}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? "operator-name-error" : undefined}
        />
        {error ? (
          <p id="operator-name-error" className="error" role="alert">
            {error}
          </p>
        ) : null}
      </div>
      {children}
    </OperatorContext.Provider>
  );
}

export function useOperator(): OperatorValue {
  const value = useContext(OperatorContext);
  if (!value) {
    throw new Error("OperatorProvider が必要です");
  }
  return value;
}
