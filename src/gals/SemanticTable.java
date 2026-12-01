package gals;

// Tabela de compatibilidade de tipos (modelo da disciplina):
// resultType(OP1, OP2, OP) e atribType(ESQ, DIR)
public class SemanticTable {

    public static final int ERR = -1;
    public static final int OK_ = 0;
    public static final int WAR = 1;

    public static final int INT = 0;
    public static final int FLO = 1;
    public static final int CHA = 2;
    public static final int STR = 3;
    public static final int BOO = 4;
    public static final int VOID = 5;

    // vetor usado sem indice (ex.: passado como argumento) = VET + tipo do elemento
    public static final int VET = 10;

    public static final int SUM = 0; // +
    public static final int SUB = 1; // -
    public static final int MUL = 2; // *
    public static final int DIV = 3; // /
    public static final int MOD = 4; // %
    public static final int REL = 5; // < > <= >=
    public static final int EQ  = 6; // == !=
    public static final int LOG = 7; // && ||
    public static final int BIT = 8; // & | ^ << >>

    public static final String[] NOMES = {"int", "float", "char", "string", "bool", "void"};

    private static final int[][] atribTable = {
        //            INT  FLO  CHA  STR  BOO   (direita)
        /* INT */  { OK_, WAR, OK_, ERR, ERR },
        /* FLO */  { OK_, OK_, OK_, ERR, ERR },
        /* CHA */  { WAR, ERR, OK_, ERR, ERR },
        /* STR */  { ERR, ERR, OK_, OK_, ERR },
        /* BOO */  { ERR, ERR, ERR, ERR, OK_ },
    };

    // tabela [OP][TP1][TP2] gerada a partir das regras abaixo
    private static final int[][][] TABELA = new int[9][5][5];

    static {
        for (int op = 0; op < 9; op++)
            for (int a = 0; a < 5; a++)
                for (int b = 0; b < 5; b++)
                    TABELA[op][a][b] = calcula(a, b, op);
    }

    private static boolean numerico(int t) { return t == INT || t == FLO || t == CHA; }
    private static boolean inteiro(int t) { return t == INT || t == CHA; }

    private static int calcula(int a, int b, int op) {
        switch (op) {
            case SUM:
                if (a == STR && (b == STR || b == CHA) || a == CHA && b == STR) return STR;
            case SUB: case MUL: case DIV:
                if (!numerico(a) || !numerico(b)) return ERR;
                return (a == FLO || b == FLO) ? FLO : INT;
            case MOD:
            case BIT:
                return inteiro(a) && inteiro(b) ? INT : ERR;
            case REL:
                return numerico(a) && numerico(b) ? BOO : ERR;
            case EQ:
                return (a == b || numerico(a) && numerico(b)) ? BOO : ERR;
            case LOG:
                return a == BOO && b == BOO ? BOO : ERR;
        }
        return ERR;
    }

    public static int resultType(int TP1, int TP2, int OP) {
        if (TP1 < 0 || TP1 > BOO || TP2 < 0 || TP2 > BOO) return ERR;
        return TABELA[OP][TP1][TP2];
    }

    // operadores unarios: ! (LOG), ~ (BIT), + e - (SUB)
    public static int unaryType(int TP, int OP) {
        if (TP < 0 || TP > BOO) return ERR;
        if (OP == LOG) return TP == BOO ? BOO : ERR;
        if (OP == BIT) return inteiro(TP) ? INT : ERR;
        return numerico(TP) ? (TP == FLO ? FLO : INT) : ERR;
    }

    public static int atribType(int TP1, int TP2) {
        if (TP1 >= VET || TP2 >= VET) return TP1 == TP2 ? OK_ : ERR;
        if (TP1 < 0 || TP1 > BOO || TP2 < 0 || TP2 > BOO) return ERR;
        return atribTable[TP1][TP2];
    }

    public static int operador(String lexema) {
        switch (lexema) {
            case "+": return SUM;
            case "-": return SUB;
            case "*": return MUL;
            case "/": return DIV;
            case "%": return MOD;
            case "<": case ">": case "<=": case ">=": return REL;
            case "==": case "!=": return EQ;
            case "&&": case "||": case "!": return LOG;
            default: return BIT; // & | ^ ~ << >>
        }
    }

    public static String nome(int tipo) {
        if (tipo == ERR) return "erro";
        if (tipo >= VET) return NOMES[tipo - VET] + "[]";
        return NOMES[tipo];
    }

    public static int tipo(String nome) {
        for (int i = 0; i < NOMES.length; i++)
            if (NOMES[i].equals(nome)) return i;
        return ERR;
    }
}
