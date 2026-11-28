import React from 'react';

// 벡터에 워드마크를 포함하여 별도 브랜드 폰트 설치 없이 동일한 형태를 유지한다.
export function BrandLogo() {
  return (
    <img
      className="lufilt-brand-logo"
      src="/brand/logo.svg"
      alt=""
      aria-hidden="true"
      width={872}
      height={250}
    />
  );
}
