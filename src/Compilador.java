import gals.*;

import java.awt.*;
import java.io.StringReader;
import java.nio.file.Files;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

public class Compilador extends JFrame {

    private static final Font FONTE = new Font(Font.MONOSPACED, Font.PLAIN, 14);
    private static final String[] COLUNAS = {"Nome", "Tipo", "Modalidade", "Escopo", "Inicializado", "Usado", "Vetor", "Tamanho", "Pos. Param", "Parametros", "Linha"};

    private final JTextArea editor = new JTextArea();
    private final JTextArea mensagens = new JTextArea();
    private final JTextArea asm = new JTextArea();
    private final DefaultTableModel modeloTabela = new DefaultTableModel(COLUNAS, 0) {
        public boolean isCellEditable(int l, int c) { return false; }
    };
    private final JTabbedPane abas = new JTabbedPane();

    public Compilador() {
        super("Compilador - T5/T6 Geracao de Codigo BIP");
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        editor.setFont(FONTE);
        editor.setTabSize(4);
        editor.setText(EXEMPLO);
        JTextArea numeros = new JTextArea("1");
        numeros.setFont(FONTE);
        numeros.setEditable(false);
        numeros.setBackground(new Color(235, 235, 235));
        editor.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void atualiza() {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i <= editor.getLineCount(); i++) sb.append(i).append('\n');
                numeros.setText(sb.toString());
            }
            public void insertUpdate(javax.swing.event.DocumentEvent e) { atualiza(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { atualiza(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { atualiza(); }
        });
        editor.setText(editor.getText());
        JScrollPane scrollEditor = new JScrollPane(editor);
        scrollEditor.setRowHeaderView(numeros);

        mensagens.setFont(FONTE);
        mensagens.setEditable(false);
        asm.setFont(FONTE);
        asm.setEditable(false);
        asm.setTabSize(4);

        JTable tabela = new JTable(modeloTabela);
        tabela.setFont(FONTE);
        tabela.setRowHeight(22);
        tabela.getTableHeader().setFont(FONTE.deriveFont(Font.BOLD));
        tabela.setAutoCreateRowSorter(true);

        abas.addTab("Mensagens", new JScrollPane(mensagens));
        abas.addTab("Tabela de Simbolos", new JScrollPane(tabela));
        abas.addTab("Codigo Assembly (BIP)", new JScrollPane(asm));

        JToolBar barra = new JToolBar();
        barra.setFloatable(false);
        barra.add(botao("Novo", () -> editor.setText("")));
        barra.add(botao("Abrir", this::abrir));
        barra.add(botao("Salvar", this::salvar));
        barra.addSeparator();
        barra.add(botao("Compilar (F5)", this::compilar));
        barra.add(botao("Salvar ASM", this::salvarAsm));

        editor.getInputMap().put(KeyStroke.getKeyStroke("F5"), "compilar");
        editor.getActionMap().put("compilar", new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent e) { compilar(); }
        });

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, scrollEditor, abas);
        split.setResizeWeight(0.6);

        add(barra, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        setSize(1200, 800);
        setLocationRelativeTo(null);
    }

    private JButton botao(String texto, Runnable acao) {
        JButton b = new JButton(texto);
        b.setFont(FONTE);
        b.addActionListener(e -> acao.run());
        return b;
    }

    private void compilar() {
        String fonte = editor.getText();
        Lexico lexico = new Lexico(new StringReader(fonte));
        Sintatico sintatico = new Sintatico();
        Semantico semantico = new Semantico(fonte);
        StringBuilder sb = new StringBuilder();
        asm.setText("");
        try {
            sintatico.parse(lexico, semantico);
            java.util.List<String> todas = new java.util.ArrayList<>(semantico.erros);
            todas.addAll(semantico.avisos);
            todas.sort(java.util.Comparator.comparingInt(m -> Integer.parseInt(m.substring(6, m.indexOf(':')))));
            for (String m : todas) sb.append(m).append('\n');
            sb.append(semantico.erros.isEmpty()
                    ? "\nPrograma compilado com sucesso (" + semantico.avisos.size() + " aviso(s))."
                    : "\nCompilacao com " + semantico.erros.size() + " erro(s) semantico(s) e " + semantico.avisos.size() + " aviso(s).");
            asm.setText(semantico.erros.isEmpty() ? semantico.asm : "Codigo nao gerado: corrija os erros semanticos.");
        } catch (LexicalError e) {
            sb.append("Linha ").append(linha(fonte, e.getPosition())).append(": [ERRO LEXICO] ")
              .append(e.getMessage()).append(" -> '").append(trecho(fonte, e.getPosition())).append("'");
        } catch (SyntaticError e) {
            sb.append("Linha ").append(linha(fonte, e.getPosition())).append(": [ERRO SINTATICO] ")
              .append(e.getMessage()).append(" (encontrado '").append(trecho(fonte, e.getPosition())).append("')");
        } catch (SemanticError e) {
            sb.append("Linha ").append(linha(fonte, e.getPosition())).append(": [ERRO SEMANTICO] ").append(e.getMessage());
        } catch (RuntimeException e) {
            sb.append("Erro interno: ").append(e);
        }
        mensagens.setText(sb.toString());

        modeloTabela.setRowCount(0);
        for (Simbolo s : semantico.tabela) {
            StringBuilder params = new StringBuilder();
            for (Simbolo p : s.parametros)
                params.append(params.length() > 0 ? ", " : "").append(SemanticTable.nome(p.tipoUso())).append(' ').append(p.nome);
            modeloTabela.addRow(new Object[]{
                s.nome, SemanticTable.nome(s.tipo), s.modalidade, s.escopo,
                s.inicializado ? "V" : "F", s.usado ? "V" : "F", s.vetor ? "V" : "F",
                s.vetor && s.tamanho > 0 ? s.tamanho : "", s.posParam > 0 ? s.posParam : "",
                params.toString(), s.linha
            });
        }
        abas.setSelectedIndex(0);
    }

    private static int linha(String fonte, int pos) {
        int l = 1;
        for (int i = 0; i < pos && i < fonte.length(); i++)
            if (fonte.charAt(i) == '\n') l++;
        return l;
    }

    private static String trecho(String fonte, int pos) {
        if (pos < 0 || pos >= fonte.length() || fonte.substring(pos).isBlank()) return "fim do arquivo";
        int fim = pos;
        while (fim < fonte.length() && !Character.isWhitespace(fonte.charAt(fim))) fim++;
        return fonte.substring(pos, Math.max(fim, pos + 1));
    }

    private void abrir() {
        JFileChooser fc = new JFileChooser(".");
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            editor.setText(Files.readString(fc.getSelectedFile().toPath()));
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Erro ao abrir: " + e.getMessage());
        }
    }

    private void salvarAsm() {
        JFileChooser fc = new JFileChooser(".");
        fc.setSelectedFile(new java.io.File("programa.asm"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.writeString(fc.getSelectedFile().toPath(), asm.getText());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Erro ao salvar: " + e.getMessage());
        }
    }

    private void salvar() {
        JFileChooser fc = new JFileChooser(".");
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            Files.writeString(fc.getSelectedFile().toPath(), editor.getText());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Erro ao salvar: " + e.getMessage());
        }
    }

    private static final String EXEMPLO = """
            programa geracao
                // declaracoes de variaveis e vetores (.data)
                int a, b, c, i;
                int v[5];
                int x = 10;

                // entrada (variaveis e vetores)
                leia(a, b);
                i = 2;
                leia(v[i]);

                // atribuicoes para variaveis e vetores
                v[0] = a;
                v[1] = 0x0F;
                v[i + 1] = v[0] + v[1];

                // aritmeticas e bit a bit
                c = a + b - 3;
                c = c + (v[i] - v[0]);
                c = (a & 0b1100) | (b ^ x);
                c = ~a + -b;
                c = (a << 2) >> 1;
                x = x - v[i + 1];

                // saida (inteiros, variaveis e vetores)
                escreva(42, c, x);
                escreva(v[i], v[i + 1]);
            fim
            """;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Compilador().setVisible(true));
    }
}
