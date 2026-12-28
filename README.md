# SimIlu

Simulador de iluminação viária para Android. Calcula iluminância a partir de arquivos fotométricos, compara luminárias e gera relatórios, tudo no próprio aparelho e sem conexão com a internet.

[![Build](https://github.com/Rudiardi/SimIlu/actions/workflows/android-release.yml/badge.svg)](https://github.com/Rudiardi/SimIlu/actions/workflows/android-release.yml)
![Versão](https://img.shields.io/badge/versão-2.1-blue)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-green)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-purple)

> Ferramenta de apoio técnico. Os resultados dependem da qualidade da curva fotométrica e das premissas adotadas, e não substituem a verificação normativa do projeto.

## Funcionalidades

**Simulação**
- Importação de arquivos IES (LM-63, tipo C, `TILT=NONE`) e curvas didáticas sintéticas.
- Iluminância média, mínima, máxima e uniformidade U₀, com matriz detalhada.
- Geometria configurável: disposição unilateral, alternada ou oposta, mão única ou dupla, canteiro central e posteamento lateral ou central.
- Vista 3D da via com mapa em cores falsas (OpenGL ES 2.0).
- Medição do vão entre postes por GPS.

**Comparação de luminárias (A/B)**
- Importação de IES e EULUMDAT (LDT).
- Mapas lado a lado, em cortina, de diferença e de razão.
- Curvas fotométricas, sólido 3D, perfis e distribuição de iluminância.
- Fluxo zonal, zonas LCS, código de fluxo CIE, tipo IES e fator de utilização.
- Equivalência de fluxo, estimativa de energia e custo, varredura de vão ou altura e metas de projeto.
- Exportação em PDF, HTML, CSV e PNG; salvamento da comparação em JSON.
- Relatório PDF com corte transversal vetorial da via, conforme a disposição e o posteamento configurados.

**Medição em campo**
- Registro de uma malha de iluminâncias medidas, com colagem a partir de planilhas e cálculo de Em, Emin, Emax e U₀.

## Em desenvolvimento (2.5.3)

Os itens abaixo estão na branch `feature/ui-refresh-v2.5` ([PR #3](https://github.com/Rudiardi/SimIlu/pull/3)) e **ainda não fazem parte do APK publicado**:

- Nova interface, com tema claro e escuro e fonte Inter.
- Aba **Desempenho**: resolve a variável deixada em branco para as classes V1–V5 (referência histórica) e C0–C5, considerando somente iluminância média e uniformidade.
- Vistas 3D sincronizadas (pan, zoom e rotação) na comparação da via.
- Escala de cores falsas editável.
- Cálculo do vão máximo para as classes V1–V5.
- Opção de abrir ou compartilhar o PDF logo após a exportação.

## Limitações conhecidas

- **Na versão publicada, abrir Comparar → Via em 2D fecha o aplicativo.** A correção ainda não foi incorporada à `main`.

- O cálculo é de **iluminância**. Luminância e ofuscamento por limiar (TI) não são calculados.
- A convenção de rotação padrão (90°) e o modelo de inclinação (tilt) estão pendentes de validação contra um software de referência.
- A aba Simulação ainda não importa LDT, apesar do rótulo do botão.
- As preferências de MF, fluxo, escala de cores e separador decimal são salvas, mas ainda não são aplicadas nas demais telas.
- Na aba Simulação, o recuo do poste é medido a partir da borda externa da calçada, e não do meio-fio.
- A classificação BUG não está implementada.

## Instalação

Baixe o APK na página de [Releases](https://github.com/Rudiardi/SimIlu/releases) e instale no aparelho (Android 8.0 ou superior).

Os APKs são para testes: são assinados com a chave de depuração. Para atualizar, pode ser necessário desinstalar a versão anterior.

## Compilação

Requisitos:

| Ferramenta | Versão |
|---|---|
| JDK | 17 |
| Gradle | 8.10.2 |
| Android SDK | API 35 |

O repositório não inclui o Gradle Wrapper; use uma instalação local do Gradle.

```bash
git clone https://github.com/Rudiardi/SimIlu.git
cd SimIlu

gradle :app:assembleDebug        # gera o APK de depuração
gradle :app:testDebugUnitTest    # executa os testes unitários
```

O APK é gerado em `app/build/outputs/apk/debug/`.

## Arquitetura

Aplicativo de módulo único em Kotlin, com Jetpack Compose e Material 3. Código em `app/src/main/java/br/com/similu/`:

| Pacote | Responsabilidade |
|---|---|
| `ies` | Leitura de arquivos IES e LDT |
| `photometry` | Motor de iluminância, análises e gráficos fotométricos |
| `comparison` | Tela de comparação, mapas, exportadores e croqui do relatório |
| `measurement` | Medição em campo |
| `scene3d` | Renderização 3D da via |
| `gps` | Medição de distância |
| `settings` | Preferências (DataStore) e tela de ajustes |
| `navigation` | Abas e estado das telas |
| `ui` | Componentes compartilhados |

## Integração contínua

O fluxo [`android-release.yml`](.github/workflows/android-release.yml) compila, testa e gera os APKs a cada envio para a `main`, além de publicá-los em Releases. Tags `v*` criam uma versão nomeada.

## Contribuição

1. Crie uma branch a partir da `main`.
2. Use mensagens no padrão [Conventional Commits](https://www.conventionalcommits.org/pt-br/) (`feat:`, `fix:`, `docs:`).
3. Garanta que os testes passem antes de abrir o pull request.

## Licença

Ainda não definida.

A fonte Inter, incluída no aplicativo, é distribuída sob a [SIL Open Font License](app/src/main/assets/licenses/inter_ofl.txt).
