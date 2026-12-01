package gals;

import java.util.ArrayList;
import java.util.List;

public class Simbolo {
    public String nome;
    public int tipo;
    public String modalidade; // variavel, vetor, parametro, funcao, programa
    public String escopo;
    public boolean inicializado;
    public boolean usado;
    public boolean vetor;
    public int tamanho;
    public int posParam;      // posicao do parametro (1..n), 0 se nao for parametro
    public int linha;
    public String rotulo;     // nome no assembly (sufixado quando o nome se repete em outro escopo)
    public List<Simbolo> parametros = new ArrayList<>();

    public Simbolo(String nome, int tipo, String modalidade, String escopo, int linha) {
        this.nome = nome;
        this.tipo = tipo;
        this.modalidade = modalidade;
        this.escopo = escopo;
        this.linha = linha;
    }

    public boolean isFuncao() {
        return modalidade.equals("funcao");
    }

    // tipo empilhado quando o identificador aparece sem indice
    public int tipoUso() {
        return vetor ? SemanticTable.VET + tipo : tipo;
    }
}
