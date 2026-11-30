package txteditor.windows;

import com.formdev.flatlaf.util.UIScale;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.*;
import txteditor.core.TextKeys;

/** 查找栏的输入框、替换行和结果提示。 */
final class SearchBar extends JPanel {
    final JTextField query = new JTextField(14);
    final JTextField replacement = new JTextField(14);
    final JPanel replaceRow = new JPanel(new BorderLayout(UIScale.scale(10), 0));
    final JLabel result = new JLabel("区分大小写 · 按字面查找 · 末尾自动回绕");

    SearchBar(JButton previous, JButton next, JButton close, JButton replaceOne, JButton replaceAll) {
        super(new BorderLayout(0, UIScale.scale(8)));
        surface(this);
        query.getAccessibleContext().setAccessibleName(TextKeys.FIND_PATTERN);
        replacement.getAccessibleContext().setAccessibleName("替换文本");
        result.putClientProperty("FlatLaf.styleClass", "muted");
        setBorder(BorderFactory.createEmptyBorder(0, UIScale.scale(20), UIScale.scale(14), UIScale.scale(20)));
        JPanel findRow = surface(new JPanel(new BorderLayout(UIScale.scale(10), 0)));
        JLabel findLabel = new JLabel("查找"); findLabel.setLabelFor(query); findRow.add(findLabel, BorderLayout.WEST);
        query.putClientProperty("JTextField.placeholderText", TextKeys.FIND_PATTERN);
        replacement.putClientProperty("JTextField.placeholderText", "输入替换内容（可留空）");
        findRow.add(query, BorderLayout.CENTER);
        JPanel findButtons = surface(new JPanel(new FlowLayout(FlowLayout.RIGHT, UIScale.scale(4), 0)));
        findButtons.add(previous);
        findButtons.add(next); findButtons.add(close);
        findRow.add(findButtons, BorderLayout.EAST);
        surface(replaceRow); JLabel replaceLabel = new JLabel("替换"); replaceLabel.setLabelFor(replacement);
        replaceRow.add(replaceLabel, BorderLayout.WEST); replaceRow.add(replacement, BorderLayout.CENTER);
        JPanel replaceButtons = new JPanel(new FlowLayout(FlowLayout.TRAILING, UIScale.scale(4), 0));
        replaceButtons.setOpaque(false);
        replaceButtons.add(replaceOne);
        replaceButtons.add(replaceAll);
        replaceRow.add(replaceButtons, BorderLayout.EAST);
        JPanel searchRows = surface(new JPanel(new BorderLayout(0, UIScale.scale(8))));
        searchRows.add(findRow, BorderLayout.NORTH); searchRows.add(replaceRow, BorderLayout.SOUTH);
        add(searchRows, BorderLayout.CENTER); add(result, BorderLayout.SOUTH);
        result.setToolTipText("区分大小写 · 按字面查找 · 末尾自动回绕");
        setVisible(false);
    }

    private static JPanel surface(JPanel panel) {
        panel.putClientProperty("FlatLaf.styleClass", "surface");
        return panel;
    }
}
