# Compilador para o processador BIP

Trabalho de Compiladores (T1 a T6): analisador léxico, sintático e semântico gerados com o WebGALS, IDE em Java Swing e geração de código assembly para o processador BIP (executável no Bipide 3.0).

## Grupo

- Gabriel Junkes
- João Marcos Rosa
- Leonardo Jibran

## Estrutura

```
Compilador.gals      gramática do WebGALS (tokens, gramática LL(1) e ações semânticas)
Compilador.jar       compilador pronto para executar
build.sh             script de compilação
src/Compilador.java  IDE (editor, mensagens, tabela de símbolos e código assembly)
src/gals/            léxico, sintático (gerados pelo GALS) e semântico/gerador de código
exemplos/            programas de teste
```

## Requisitos

Java 17 ou superior (JDK para compilar, JRE para só executar). Para conferir a versão: `java -version`.

## Como executar

```
java -jar Compilador.jar
```

Se aparecer `UnsupportedClassVersionError`, recompile com o seu JDK (próxima seção).

## Como compilar

macOS / Linux:

```
sh build.sh
java -jar Compilador.jar
```

Windows (Prompt de Comando, dentro da pasta do projeto):

```
mkdir bin
javac -encoding UTF-8 -d bin src/gals/*.java src/*.java
java -cp bin Compilador
```

## Como usar

1. Digite um programa no editor ou abra um arquivo de `exemplos/`.
2. Clique em **Compilar (F5)**. Erros e avisos aparecem no painel de mensagens, e a tabela de símbolos e o código assembly aparecem nas abas.
3. Clique em **Salvar ASM** e abra o arquivo `.asm` no Bipide 3.0 para executar.

## Gramática (GALS)

O arquivo `Compilador.gals` abre no WebGALS. Para regenerar o analisador, gere os arquivos em Java e substitua `Lexico.java`, `Sintatico.java`, `ScannerConstants.java` e `ParserConstants.java` em `src/gals/`. O `Semantico.java` é escrito à mão e não deve ser substituído.

## A linguagem

```
programa exemplo
    int a, b, v[5];
    bool ok = verdadeiro;

    funcao int soma(int x, int y)
        retorne x + y;
    fim

    leia(a, b);
    se (a > b) entao
        escreva(a);
    senao
        escreva(b);
    fim

    enquanto (a < 10)
        a = a + 1;
    fim

    repita
        a = a - 1;
    fim enquanto (a > 0);

    para (int i = 0; i < 5; i = i + 1)
        v[i] = soma(i, 1);
    fim
fim
```

- Tipos: `int`, `float`, `char`, `string`, `bool`, `void` (para procedimentos).
- Literais: decimal, hexadecimal (`0x1F`), binário (`0b101`), real, `'c'`, `"texto"`, `verdadeiro`/`falso`.
- Comentários: `// linha` e `/* bloco */`.

## O que cada trabalho implementa

| Trabalho | Conteúdo |
|---|---|
| T1 | Tokens: palavras reservadas, operadores, identificadores, literais e comentários |
| T2 | IDE e gramática: declarações, `se`/`senao`, `enquanto`, `para`, `repita`, `leia`, `escreva`, atribuições, sub-rotinas e expressões |
| T3 | Tabela de símbolos, escopos, unicidade, avisos de não usado e de não inicializado, compatibilidade de tipos |
| T4 | Geração de código: `.data`, entrada, saída, atribuições, soma, subtração e operações bit a bit |
| T5 | Operadores relacionais, desvios simples e compostos, `enquanto`, `repita`, `para` e aninhamentos |
| T6 | Chamadas de sub-rotinas, passagem de parâmetros por cópia (inclusive vetores), retorno de funções em expressões, conferência de tipo, ordem e quantidade de parâmetros |

## Geração de código: decisões

- **Condições:** uma comparação usada como condição vira desvio direto (`LD a / SUB b / BLE rotulo`). Usada como valor (`ok = a > b;`), vira 0 ou 1. `&&` e `||` usam `AND`/`OR` sobre esses valores, e `!` inverte a comparação.
- **Rótulos:** cada estrutura tem rótulos únicos (`SE1_FALSO`, `ENQ2_INI`, `PARA3_FIM`, `REP4_INI`), o que permite aninhar à vontade.
- **Parâmetros:** cada parâmetro é uma variável global da rotina. Os argumentos são avaliados primeiro e copiados para os parâmetros só antes do `CALL`. Vetores são copiados elemento por elemento.
- **Retorno:** o valor retornado volta no ACC.
- **Temporários:** cada rotina tem os seus (`soma_temp1`...), para que uma chamada não sobrescreva os valores de quem chamou.

## Limitações

- O BIP não tem multiplicação, divisão nem resto: `*`, `/` e `%` são verificados, mas não geram código (o compilador avisa).
- O BIP não tem saída de texto: strings em `escreva` são ignoradas (o compilador avisa).
- Recursão não é suportada, porque o BIP não tem pilha de dados (o compilador avisa).
- `&&` e `||` avaliam os dois lados, sem curto-circuito.
- Deslocamentos (`<<`, `>>`) só aceitam quantidade constante.

## Exemplos

| Arquivo | O que demonstra |
|---|---|
| `1_correto.txt` | Programa completo sem erros |
| `2_erros.txt` a `8_sintaxe.txt` | Erros e avisos semânticos e sintáticos (T3) |
| `9_geracao_codigo.txt` | Geração de código do T4 |
| `10_relacionais_desvios.txt` | Relacionais, `se` e `se/senao` |
| `11_lacos.txt` | `enquanto`, `repita` e `para` |
| `12_aninhamentos.txt` | Laços e desvios aninhados |
| `13_subrotinas.txt` | Chamadas, parâmetros por cópia e retorno |
| `14_erros_parametros.txt` | Mensagens de erro de chamadas (tipo, ordem, quantidade, rotina inexistente) |
| `15_geracao_t5_t6.txt` | Demonstração completa de T5 e T6 |
