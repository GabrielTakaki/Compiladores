package gals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static gals.SemanticTable.*;

public class Semantico implements Constants
{
    // identificador em uso (variavel, vetor ou funcao) aguardando ser resolvido
    private static class Uso {
        String nome;
        int linha;
        boolean indexado;
        Operando indice;
        Uso(String nome, int linha) { this.nome = nome; this.linha = linha; }
    }

    // chamada de sub-rotina em andamento: argumentos ficam guardados ate o CALL
    private static class Chamada {
        Simbolo funcao;
        int linha;
        int argumentos;
        final List<Operando> args = new ArrayList<>();
        Chamada(Simbolo funcao, int linha) { this.funcao = funcao; this.linha = linha; }
    }

    // estrutura de controle aberta (se, enquanto, para, repita): rotulos unicos por bloco
    private static class Bloco {
        final String tipo;
        final int n;
        boolean temSenao;
        final StringBuilder incremento = new StringBuilder(); // pos-operacao do 'para'
        Bloco(String tipo, int n) { this.tipo = tipo; this.n = n; }
        String rotulo(String sufixo) { return tipo + n + "_" + sufixo; }
    }

    // valor de uma (sub)expressao na geracao de codigo:
    // I = imediato, V = variavel, T = temporario, N = sem codigo (string/erro),
    // R = relacional ainda nao avaliado (a op b): vira desvio direto numa condicao
    //     ou 0/1 quando usado como valor
    private record Operando(char tipo, String valor, String op, Operando a, Operando b) {
        Operando(char tipo, String valor) { this(tipo, valor, null, null, null); }
    }
    private static final Operando SEM = new Operando('N', "");

    public final List<Simbolo> tabela = new ArrayList<>();
    public final List<String> erros = new ArrayList<>();
    public final List<String> avisos = new ArrayList<>();
    public String asm = "";

    private final String fonte;
    private final Deque<String> escopos = new ArrayDeque<>();
    private final Deque<Integer> tipos = new ArrayDeque<>();
    private final Deque<String> operadores = new ArrayDeque<>();
    private final Deque<Uso> usos = new ArrayDeque<>();
    private final Deque<Chamada> chamadas = new ArrayDeque<>();
    private final Deque<Bloco> controle = new ArrayDeque<>();

    private final Deque<Operando> operandos = new ArrayDeque<>();
    private final Deque<String> tempsLivres = new ArrayDeque<>();
    private final Map<String, Integer> temps = new LinkedHashMap<>(); // prefixo -> quantidade
    private final StringBuilder principal = new StringBuilder();
    private final StringBuilder rotinas = new StringBuilder();
    private StringBuilder desvio; // quando != null, o codigo vai para ca (incremento do 'para')
    private int rotulos;

    private int tipoAtual;
    private Simbolo ultimaDeclaracao;
    private Simbolo funcaoAtual;
    private boolean retornou;
    private int contadorBlocos;

    public Semantico(String fonte)
    {
        this.fonte = fonte;
    }

    public void executeAction(int action, Token token) throws SemanticError
    {
        int linha = linha(token.getPosition());
        switch (action) {
            // ---------- programa ----------
            case 0: {
                escopos.push("global");
                Simbolo p = new Simbolo(token.getLexeme(), VOID, "programa", "global", linha);
                p.usado = true;
                tabela.add(p);
                break;
            }
            case 99:
                escopos.pop();
                for (Simbolo s : tabela)
                    if (!s.usado)
                        aviso(s.linha, s.modalidade + " '" + s.nome + "' declarado(a) e nao usado(a) (escopo " + s.escopo + ")");
                asm = montaAsm();
                break;

            // ---------- declaracoes ----------
            case 1: tipoAtual = tipo(token.getLexeme()); break;
            case 5: tipoAtual = VOID; break;
            case 2:
                ultimaDeclaracao = declara(token, "variavel", linha);
                break;
            case 3:
                ultimaDeclaracao.vetor = true;
                ultimaDeclaracao.modalidade = "vetor";
                ultimaDeclaracao.tamanho = Integer.parseInt(token.getLexeme());
                if (ultimaDeclaracao.tamanho <= 0)
                    erro(linha, "vetor '" + ultimaDeclaracao.nome + "' deve ter tamanho maior que zero");
                break;
            case 4:
                verificaAtribuicao(ultimaDeclaracao, tipos.pop(), linha);
                ultimaDeclaracao.inicializado = true;
                carrega(operandos.pop());
                gera("STO", ultimaDeclaracao.rotulo);
                break;

            // ---------- sub-rotinas ----------
            case 10:
                funcaoAtual = declara(token, "funcao", linha);
                funcaoAtual.inicializado = true;
                escopos.push(token.getLexeme());
                tempsLivres.clear(); // cada rotina tem seus proprios temporarios
                retornou = false;
                rotinas.append(funcaoAtual.rotulo).append(":\n");
                break;
            case 12:
                if (funcaoAtual.tipo != VOID && !retornou)
                    aviso(linha, "funcao '" + funcaoAtual.nome + "' termina sem 'retorne': o valor retornado sera indefinido");
                gera("RETURN", "0");
                escopos.pop();
                funcaoAtual = null;
                tempsLivres.clear();
                break;
            case 13: {
                Simbolo p = declara(token, "parametro", linha);
                p.inicializado = true;
                funcaoAtual.parametros.add(p);
                p.posParam = funcaoAtual.parametros.size();
                ultimaDeclaracao = p;
                break;
            }
            case 14:
                ultimaDeclaracao.vetor = true;
                break;
            case 15: {
                int t = tipos.pop();
                retornou = true;
                if (funcaoAtual == null)
                    erro(linha, "'retorne' fora de sub-rotina");
                else if (funcaoAtual.tipo == VOID)
                    erro(linha, "procedimento '" + funcaoAtual.nome + "' (void) nao pode retornar valor");
                else if (t != ERR && atribType(funcaoAtual.tipo, t) == ERR)
                    erro(linha, "funcao '" + funcaoAtual.nome + "' deve retornar " + nome(funcaoAtual.tipo) + ", mas retorna " + nome(t));
                carrega(operandos.pop()); // valor de retorno vai no ACC
                gera("RETURN", "0");
                break;
            }
            case 16:
                retornou = true;
                if (funcaoAtual == null)
                    erro(linha, "'retorne' fora de sub-rotina");
                else if (funcaoAtual.tipo != VOID)
                    erro(linha, "funcao '" + funcaoAtual.nome + "' deve retornar um valor do tipo " + nome(funcaoAtual.tipo));
                gera("RETURN", "0");
                break;

            // ---------- expressoes ----------
            case 20: operadores.push(token.getLexeme()); break;
            case 21: {
                int t2 = tipos.pop();
                int t1 = tipos.pop();
                String op = operadores.pop();
                int r = resultType(t1, t2, operador(op));
                if (r == ERR && t1 != ERR && t2 != ERR)
                    erro(linha, "operacao invalida: " + nome(t1) + " " + op + " " + nome(t2));
                tipos.push(r);
                Operando b = operandos.pop();
                binario(op, operandos.pop(), b, linha);
                break;
            }
            case 22: {
                int t = tipos.pop();
                String op = operadores.pop();
                int r = unaryType(t, operador(op));
                if (r == ERR && t != ERR)
                    erro(linha, "operador '" + op + "' invalido para o tipo " + nome(t));
                tipos.push(r);
                unario(op, operandos.pop());
                break;
            }

            // ---------- uso de identificadores ----------
            case 30: usos.push(new Uso(token.getLexeme(), linha)); break;
            case 31: { // vetor[indice] em expressao
                Operando indice = operandos.pop();
                Uso u = usos.pop();
                verificaIndice(tipos.pop(), u.linha);
                Simbolo s = busca(u.nome, u.linha);
                if (s == null) { tipos.push(ERR); libera(indice); operandos.push(SEM); break; }
                if (!s.vetor) {
                    erro(u.linha, "'" + u.nome + "' nao e um vetor");
                    tipos.push(ERR);
                    libera(indice);
                    operandos.push(SEM);
                    break;
                }
                usa(s, u.linha);
                tipos.push(s.tipo);
                carrega(indice);
                gera("STO", "$indr");
                gera("LDV", s.rotulo);
                empilhaTemp();
                break;
            }
            case 32: { // inicio de chamada: nome(
                Uso u = usos.peek();
                Simbolo s = procura(u.nome);
                if (s == null)
                    erro(u.linha, "a rotina '" + u.nome + "' nao existe");
                else if (!s.isFuncao()) {
                    erro(u.linha, "'" + u.nome + "' e um(a) " + s.modalidade + ", nao uma sub-rotina");
                    s = null;
                } else {
                    s.usado = true;
                    if (s == funcaoAtual)
                        aviso(u.linha, "chamada recursiva de '" + s.nome + "': o BIP nao tem pilha de dados, parametros e variaveis locais serao sobrescritos");
                }
                chamadas.push(new Chamada(s, u.linha));
                break;
            }
            case 33: { // fim de chamada em expressao
                usos.pop();
                Chamada c = chamadas.peek();
                Simbolo f = c.funcao;
                if (f != null && f.tipo == VOID) {
                    erro(linha, "procedimento '" + f.nome + "' nao retorna valor e nao pode ser usado em expressao");
                    f = null;
                }
                f = fimChamada(f != null);
                if (f == null) { tipos.push(ERR); operandos.push(SEM); break; }
                tipos.push(f.tipo);
                empilhaTemp(); // retorno da funcao chega no ACC
                break;
            }
            case 43: { // fim de chamada como comando
                usos.pop();
                fimChamada(true);
                break;
            }
            case 34: { // variavel (ou vetor inteiro) em expressao
                Uso u = usos.pop();
                Simbolo s = busca(u.nome, u.linha);
                if (s == null) { tipos.push(ERR); operandos.push(SEM); break; }
                if (s.isFuncao()) {
                    erro(u.linha, "sub-rotina '" + u.nome + "' usada sem parenteses");
                    tipos.push(ERR);
                    operandos.push(SEM);
                    break;
                }
                usa(s, u.linha);
                tipos.push(s.tipoUso());
                operandos.push(new Operando('V', s.rotulo));
                break;
            }
            case 35: { // argumento de chamada: conferido aqui, copiado so no CALL
                Operando o = operandos.pop();
                int t = tipos.pop();
                Chamada c = chamadas.peek();
                c.argumentos++;
                c.args.add(o);
                if (c.funcao == null || c.argumentos > c.funcao.parametros.size() || t == ERR) break;
                Simbolo p = c.funcao.parametros.get(c.argumentos - 1);
                if (atribType(p.tipoUso(), t) == ERR)
                    erro(linha, "o parametro " + c.argumentos + " ('" + p.nome + "') de '" + c.funcao.nome + "' e do tipo "
                            + nome(p.tipoUso()) + ", mas foi passado " + nome(t));
                break;
            }
            case 41: { // atribuicao: alvo = expressao
                int t = tipos.pop();
                Operando valor = operandos.pop();
                Uso u = usos.pop();
                Simbolo s = alvo(u);
                if (s != null) {
                    verificaAtribuicao(s, t, u.linha);
                    s.inicializado = true;
                    if (u.indexado) {
                        valor = estabiliza(valor);
                        carrega(u.indice);
                        gera("STO", "$indr");
                        carrega(valor);
                        gera("STOV", s.rotulo);
                    } else {
                        carrega(valor);
                        gera("STO", s.rotulo);
                    }
                } else {
                    libera(valor);
                    libera(u.indice);
                }
                break;
            }
            case 44: // indice do alvo de atribuicao ou leitura (fica reservado ate o #41/#51)
                verificaIndice(tipos.pop(), linha);
                usos.peek().indexado = true;
                usos.peek().indice = operandos.pop();
                break;
            case 51: { // leia(variavel)
                Uso u = usos.pop();
                Simbolo s = alvo(u);
                if (s == null) { libera(u.indice); break; }
                s.inicializado = true;
                if (u.indexado) {
                    carrega(u.indice);
                    gera("STO", "$indr");
                    gera("LD", "$in_port");
                    gera("STOV", s.rotulo);
                } else {
                    gera("LD", "$in_port");
                    gera("STO", s.rotulo);
                }
                break;
            }

            // ---------- desvios, lacos e escopos de blocos ----------
            case 67: controle.push(new Bloco("SE", ++rotulos)); break;
            case 68: {
                Bloco b = new Bloco("ENQ", ++rotulos);
                controle.push(b);
                rotulo(b.rotulo("INI"));
                break;
            }
            case 65:
                abreBloco("para");
                controle.push(new Bloco("PARA", ++rotulos));
                break;
            case 69: rotulo(controle.peek().rotulo("INI")); break;
            case 66: {
                abreBloco("repita");
                Bloco b = new Bloco("REP", ++rotulos);
                controle.push(b);
                rotulo(b.rotulo("INI"));
                break;
            }
            case 60: { // condicao do se/enquanto/para: sai do bloco se for falsa
                Operando c = condicao(linha);
                Bloco b = controle.peek();
                desvia(c, false, b.rotulo(b.tipo.equals("SE") ? "FALSO" : "FIM"));
                break;
            }
            case 61: abreBloco("se"); break;
            case 63: {
                escopos.pop();
                abreBloco("senao");
                Bloco b = controle.peek();
                b.temSenao = true;
                gera("JMP", b.rotulo("FIM"));
                rotulo(b.rotulo("FALSO"));
                break;
            }
            case 64: abreBloco("enquanto"); break;
            case 71: desvio = controle.peek().incremento; break;
            case 72: desvio = null; break;
            case 62: { // fim de se/enquanto/para
                escopos.pop();
                Bloco b = controle.pop();
                switch (b.tipo) {
                    case "SE" -> rotulo(b.rotulo(b.temSenao ? "FIM" : "FALSO"));
                    case "ENQ" -> {
                        gera("JMP", b.rotulo("INI"));
                        rotulo(b.rotulo("FIM"));
                    }
                    case "PARA" -> {
                        codigo().append(b.incremento);
                        gera("JMP", b.rotulo("INI"));
                        rotulo(b.rotulo("FIM"));
                    }
                }
                break;
            }
            case 73: escopos.pop(); break; // fim do corpo do repita
            case 74: { // repita ... fim enquanto (cond): volta enquanto for verdadeira
                Operando c = condicao(linha);
                Bloco b = controle.pop();
                desvia(c, true, b.rotulo("INI"));
                break;
            }

            // ---------- escreva ----------
            case 70: {
                int t = tipos.pop();
                Operando o = operandos.pop();
                if (t >= VET) { erro(linha, "vetor inteiro nao pode ser escrito, use um indice"); libera(o); }
                else if (t == STR) aviso(linha, "BIP nao possui saida de texto: string ignorada na geracao de codigo");
                else {
                    carrega(o);
                    gera("STO", "$out_port");
                }
                break;
            }

            // ---------- literais ----------
            case 80: tipos.push(INT); operandos.push(new Operando('I', String.valueOf(inteiro(token.getLexeme())))); break;
            case 81: tipos.push(FLO); operandos.push(new Operando('I', String.valueOf((int) Double.parseDouble(token.getLexeme())))); break;
            case 82: tipos.push(CHA); operandos.push(new Operando('I', String.valueOf((int) token.getLexeme().charAt(1)))); break;
            case 83: tipos.push(STR); operandos.push(SEM); break;
            case 84: tipos.push(BOO); operandos.push(new Operando('I', token.getLexeme().equals("verdadeiro") ? "1" : "0")); break;
        }
    }

    // ---------------- geracao de codigo BIP ----------------

    private StringBuilder codigo()
    {
        if (desvio != null) return desvio;
        return funcaoAtual == null ? principal : rotinas;
    }

    private void gera(String instrucao, String operando)
    {
        codigo().append('\t').append(instrucao).append(' ').append(operando).append('\n');
    }

    private void rotulo(String nome)
    {
        codigo().append(nome).append(":\n");
    }

    // coloca o operando no ACC
    private void carrega(Operando o)
    {
        StringBuilder codigo = codigo();
        String sto = "\tSTO " + o.valor + "\n";
        if (o.tipo == 'R') {
            // relacional usado como valor: ACC = 1 se verdadeiro, 0 se falso
            int n = ++rotulos;
            compara(o);
            gera(direto(o.op), "REL" + n + "_V");
            gera("LDI", "0");
            gera("JMP", "REL" + n + "_F");
            rotulo("REL" + n + "_V");
            gera("LDI", "1");
            rotulo("REL" + n + "_F");
            return;
        }
        if (o.tipo == 'T' && codigo.toString().endsWith(sto))
            codigo.setLength(codigo.length() - sto.length()); // temporario acabou de ser gravado: valor ja esta no ACC
        else if (o.tipo == 'I') gera("LDI", o.valor);
        else if (o.tipo != 'N') gera("LD", o.valor);
        libera(o);
    }

    // ACC = a - b: os flags Z e N ficam prontos para o desvio
    private void compara(Operando r)
    {
        carrega(r.a);
        aplica("SUB", r.b);
    }

    // ACC = ACC <instrucao> operando (versao imediata quando o operando e constante)
    private void aplica(String instrucao, Operando o)
    {
        if (o.tipo == 'I') gera(instrucao + "I", o.valor);
        else if (o.tipo != 'N') gera(instrucao, o.valor);
        libera(o);
    }

    // desvia para 'rotulo' quando a condicao for igual a 'seVerdadeiro'
    private void desvia(Operando c, boolean seVerdadeiro, String rotulo)
    {
        switch (c.tipo) {
            case 'R' -> {
                compara(c);
                gera(seVerdadeiro ? direto(c.op) : direto(inverso(c.op)), rotulo);
            }
            case 'I' -> {
                if ((Integer.parseInt(c.valor) != 0) == seVerdadeiro) gera("JMP", rotulo);
            }
            case 'N' -> { }
            default -> {
                carrega(c);
                gera("ADDI", "0"); // atualiza os flags com o valor (0 = falso)
                gera(seVerdadeiro ? "BNE" : "BEQ", rotulo);
            }
        }
    }

    private Operando condicao(int linha)
    {
        int t = tipos.pop();
        if (t != ERR && t != BOO)
            erro(linha, "condicao deve ser do tipo bool, encontrado " + nome(t));
        return operandos.pop();
    }

    private static String direto(String op)
    {
        return switch (op) {
            case ">" -> "BGT";
            case ">=" -> "BGE";
            case "<" -> "BLT";
            case "<=" -> "BLE";
            case "==" -> "BEQ";
            default -> "BNE"; // !=
        };
    }

    private static String inverso(String op)
    {
        return switch (op) {
            case ">" -> "<=";
            case ">=" -> "<";
            case "<" -> ">=";
            case "<=" -> ">";
            case "==" -> "!=";
            default -> "==";
        };
    }

    private static boolean relacional(String op)
    {
        return switch (op) {
            case ">", ">=", "<", "<=", "==", "!=" -> true;
            default -> false;
        };
    }

    private String novoTemp()
    {
        String prefixo = funcaoAtual == null ? "temp" : funcaoAtual.rotulo + "_temp";
        String t;
        if (!tempsLivres.isEmpty()) t = tempsLivres.pop();
        else {
            int n = temps.merge(prefixo, 1, Integer::sum);
            t = prefixo + n;
        }
        gera("STO", t);
        return t;
    }

    // guarda o ACC num temporario e o empilha como resultado da subexpressao
    private void empilhaTemp()
    {
        operandos.push(new Operando('T', novoTemp()));
    }

    // relacional pendente vira 0/1 num temporario (para servir de operando de outra instrucao)
    private Operando estabiliza(Operando o)
    {
        if (o.tipo != 'R') return o;
        carrega(o);
        return new Operando('T', novoTemp());
    }

    private void libera(Operando o)
    {
        if (o == null) return;
        if (o.tipo == 'T') tempsLivres.push(o.valor);
        else if (o.tipo == 'R') { libera(o.a); libera(o.b); }
    }

    private void binario(String op, Operando a, Operando b, int linha)
    {
        if (op.equals("*") || op.equals("/") || op.equals("%")) {
            aviso(linha, "BIP nao possui instrucao para '" + op + "': operacao nao gerada");
            libera(a);
            a = SEM;
        }
        if (a.tipo == 'N' || b.tipo == 'N') { // string, erro ou operacao sem suporte: sem codigo
            libera(a);
            libera(b);
            operandos.push(SEM);
            return;
        }
        if (relacional(op)) { // avaliado so quando se souber se e condicao ou valor
            operandos.push(new Operando('R', "", op, a, estabiliza(b)));
            return;
        }
        String instrucao = switch (op) {
            case "+" -> "ADD";
            case "-" -> "SUB";
            case "&", "&&" -> "AND";
            case "|", "||" -> "OR";
            case "^" -> "XOR";
            case "<<" -> "SLL";
            case ">>" -> "SRL";
            default -> "ADD";
        };
        b = estabiliza(b);
        carrega(a);
        if (instrucao.equals("SLL") || instrucao.equals("SRL")) {
            // SLL/SRL do BIP so aceitam quantidade constante
            if (b.tipo == 'I') gera(instrucao, b.valor);
            else erro(linha, "deslocamento '" + op + "' exige quantidade constante no BIP");
            libera(b);
        } else
            aplica(instrucao, b);
        empilhaTemp();
    }

    private void unario(String op, Operando a)
    {
        switch (op) {
            case "+" -> operandos.push(a);
            case "-" -> {
                if (a.tipo == 'I') {
                    operandos.push(new Operando('I', String.valueOf(-Integer.parseInt(a.valor))));
                    return;
                }
                gera("LDI", "0");
                aplica("SUB", a);
                empilhaTemp();
            }
            case "~" -> {
                carrega(a);
                gera("NOT", "0");
                empilhaTemp();
            }
            default -> { // '!' logico
                if (a.tipo == 'R') operandos.push(new Operando('R', "", inverso(a.op), a.a, a.b));
                else if (a.tipo == 'I') operandos.push(new Operando('I', Integer.parseInt(a.valor) != 0 ? "0" : "1"));
                else if (a.tipo == 'N') operandos.push(SEM);
                else {
                    carrega(a);
                    gera("XORI", "1");
                    empilhaTemp();
                }
            }
        }
    }

    private static int inteiro(String lexema)
    {
        String l = lexema.toLowerCase();
        if (l.startsWith("0x")) return Integer.parseInt(l.substring(2), 16);
        if (l.startsWith("0b")) return Integer.parseInt(l.substring(2), 2);
        return Integer.parseInt(l);
    }

    private String montaAsm()
    {
        StringBuilder sb = new StringBuilder(".data\n");
        for (Simbolo s : tabela) {
            if (s.isFuncao() || s.modalidade.equals("programa")) continue;
            String valores = s.vetor && s.tamanho > 0 ? String.join(", ", Collections.nCopies(s.tamanho, "0")) : "0";
            sb.append('\t').append(s.rotulo).append(" : ").append(valores).append('\n');
        }
        temps.forEach((prefixo, n) -> {
            for (int i = 1; i <= n; i++)
                sb.append('\t').append(prefixo).append(i).append(" : 0\n");
        });
        return sb.append("\n.text\n_PRINCIPAL:\n").append(principal).append("\tHLT 0\n").append(rotinas).toString();
    }

    // ---------------- chamadas e parametros ----------------

    // confere a quantidade, copia os argumentos para os parametros e gera o CALL
    private Simbolo fimChamada(boolean geraCall)
    {
        Chamada c = chamadas.pop();
        Simbolo f = c.funcao;
        if (f == null || !geraCall) {
            c.args.forEach(this::libera);
            return null;
        }
        int esperados = f.parametros.size();
        if (c.argumentos != esperados) {
            erro(c.linha, "a " + (f.tipo == VOID ? "rotina" : "funcao") + " '" + f.nome + "' esperava " + esperados
                    + " parametro(s) e foram passados " + c.argumentos);
            c.args.forEach(this::libera);
            return f;
        }
        for (int i = 0; i < esperados; i++)
            copiaArgumento(f.parametros.get(i), c.args.get(i), c.linha);
        gera("CALL", f.rotulo);
        return f;
    }

    // passagem por copia: o valor do argumento vai para a variavel do parametro
    private void copiaArgumento(Simbolo p, Operando arg, int linha)
    {
        if (!p.vetor) {
            if (arg.tipo == 'N') return; // string: sem representacao no BIP
            carrega(arg);
            gera("STO", p.rotulo);
            return;
        }
        Simbolo origem = arg.tipo == 'V' ? porRotulo(arg.valor) : null;
        if (origem == null || !origem.vetor) return; // erro de tipo ja reportado
        if (origem.tamanho == 0) {
            aviso(linha, "vetor parametro '" + origem.nome + "' repassado para '" + p.nome + "': tamanho desconhecido, copia nao gerada");
            return;
        }
        p.tamanho = Math.max(p.tamanho, origem.tamanho); // o parametro comporta o maior vetor recebido
        for (int i = 0; i < origem.tamanho; i++) {
            gera("LDI", String.valueOf(i));
            gera("STO", "$indr");
            gera("LDV", origem.rotulo);
            gera("STOV", p.rotulo);
        }
    }

    private Simbolo porRotulo(String rotulo)
    {
        for (Simbolo s : tabela)
            if (rotulo.equals(s.rotulo) && !s.isFuncao()) return s;
        return null;
    }

    // ---------------- tabela de simbolos ----------------

    private Simbolo declara(Token token, String modalidade, int linha)
    {
        String nome = token.getLexeme();
        String escopo = escopos.peek();
        Simbolo s = new Simbolo(nome, tipoAtual, modalidade, escopo, linha);
        int iguais = 0;
        for (Simbolo d : tabela) {
            if (!d.nome.equals(nome)) continue;
            if (d.escopo.equals(escopo)) {
                erro(linha, "identificador '" + nome + "' ja declarado no escopo " + escopo + " (linha " + d.linha + ")");
                s.rotulo = d.rotulo;
                return s; // segue a analise sem duplicar a entrada na tabela
            }
            iguais++;
        }
        s.rotulo = iguais == 0 ? nome : nome + "_" + (iguais + 1);
        tabela.add(s);
        return s;
    }

    // procura do escopo atual ate o global, sem enxergar escopos irmaos ja fechados
    private Simbolo procura(String nome)
    {
        for (String escopo : escopos)
            for (int i = tabela.size() - 1; i >= 0; i--) {
                Simbolo s = tabela.get(i);
                if (s.nome.equals(nome) && s.escopo.equals(escopo) && !s.modalidade.equals("programa"))
                    return s;
            }
        return null;
    }

    private Simbolo busca(String nome, int linha)
    {
        Simbolo s = procura(nome);
        if (s == null)
            erro(linha, "identificador '" + nome + "' nao declarado neste escopo");
        return s;
    }

    private void usa(Simbolo s, int linha)
    {
        s.usado = true;
        if (!s.inicializado)
            aviso(linha, "'" + s.nome + "' usado(a) sem ter sido inicializado(a)");
    }

    // resolve o lado esquerdo de uma atribuicao ou leitura
    private Simbolo alvo(Uso u)
    {
        Simbolo s = busca(u.nome, u.linha);
        if (s == null) return null;
        if (s.isFuncao()) {
            erro(u.linha, "nao e possivel atribuir valor a sub-rotina '" + u.nome + "'");
            return null;
        }
        if (u.indexado && !s.vetor) {
            erro(u.linha, "'" + u.nome + "' nao e um vetor");
            return null;
        }
        if (!u.indexado && s.vetor) {
            erro(u.linha, "vetor '" + u.nome + "' usado sem indice");
            return null;
        }
        return s;
    }

    private void verificaAtribuicao(Simbolo s, int t, int linha)
    {
        if (t == ERR) return;
        int r = atribType(s.tipo, t);
        if (r == ERR)
            erro(linha, "atribuicao incompativel: '" + s.nome + "' (" + nome(s.tipo) + ") recebendo " + nome(t));
        else if (r == WAR)
            aviso(linha, "possivel perda de precisao: '" + s.nome + "' (" + nome(s.tipo) + ") recebendo " + nome(t));
    }

    private void verificaIndice(int t, int linha)
    {
        if (t != ERR && t != INT && t != CHA)
            erro(linha, "indice de vetor deve ser inteiro, encontrado " + nome(t));
    }

    private void abreBloco(String tipo)
    {
        escopos.push(escopos.peek() + "." + tipo + (++contadorBlocos));
    }

    // ---------------- mensagens ----------------

    private int linha(int posicao)
    {
        int l = 1;
        for (int i = 0; i < posicao && i < fonte.length(); i++)
            if (fonte.charAt(i) == '\n') l++;
        return l;
    }

    private void erro(int linha, String msg)
    {
        erros.add("Linha " + linha + ": [ERRO] " + msg);
    }

    private void aviso(int linha, String msg)
    {
        avisos.add("Linha " + linha + ": [AVISO] " + msg);
    }
}
