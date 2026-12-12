import enums.UnitOutput;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ObservableValue;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Shape;
import javafx.scene.transform.Scale;
import javafx.stage.Modality;
import javafx.stage.Stage;
import org.apache.commons.math3.util.Precision;
import solvers.SolverUnitConverter;

import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.function.DoubleUnaryOperator;


/** Панель ручного ввода высот, просмотра результатов и построения диаграмм. */
final class ManualHeightPane extends VBox {
    private final TableView<HeightRow> table = new TableView<>();
    // Отдельный список сохраняет ручной ввод при переключении на расчёт по диапазону.
    private final ObservableList<HeightRow> manualRows = FXCollections.observableArrayList();
    private final TextField heightInput = new TextField();
    private final ObservableValue<String> inputUnit;
    private final UnitOutput[] units;
    private boolean hasResults;
    private final SimpleObjectProperty<Engine> rangeCalculation = new SimpleObjectProperty<>();
    // Единицы последнего расчёта нужны и для вкладки, которая строится позже.
    private UnitOutput[] rangeUnits;
    private static final KeyCombination COPY_SHORTCUT = new KeyCodeCombination(KeyCode.C, KeyCombination.SHORTCUT_DOWN);
    // Ориентир для равномерного отбора. Характерные точки ряда добавляются сверх него.
    private static final int CHART_SAMPLE_TARGET = 800;
    private static final int IMAGE_SCALE = 2;

    /** Хранит исходную высоту и ссылку на её строку в расчётных массивах. */
    private static final class HeightRow {
        private final double height;
        // Индекс не зависит от сортировки таблицы. Значение -1 означает, что строка ещё не рассчитана.
        private int resultIndex = -1;

        private HeightRow(double height) {
            this.height = height;
        }
    }

    /** Настраивает ввод произвольного списка высот и прокручиваемую таблицу. */
    ManualHeightPane(ObservableValue<String> inputUnit, ObservableValue<Boolean> manualMode, UnitOutput[] units) {
        super(8);
        this.inputUnit = inputUnit;
        this.units = units;
        setPadding(new Insets(1, 10, 10, 10));
        setPrefWidth(550);
        setMinWidth(240);
        heightInput.setAccessibleText("Высота для расчёта");
        var enteredHeight = Bindings.createDoubleBinding(this::parseEnteredHeight, heightInput.textProperty());
        var duplicateHeight = Bindings.createBooleanBinding(
                () -> manualRows.stream().anyMatch(row -> row.height == enteredHeight.get()),
                enteredHeight, manualRows);
        Button add = new Button("Добавить");
        add.disableProperty().bind(Bindings.createBooleanBinding(
                () -> !Double.isFinite(enteredHeight.get()), enteredHeight).or(duplicateHeight));
        add.setOnAction(event -> addHeight());
        heightInput.setOnAction(event -> {
            if (!add.isDisabled()) {
                addHeight();
            }
        });
        Button remove = new Button("Удалить");
        remove.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        remove.setOnAction(event -> {
            HeightRow selected = table.getSelectionModel().getSelectedItem();
            if (manualRows.remove(selected)) {
                clearResults(true);
            }
        });
        table.setItems(manualRows);
        table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        table.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (COPY_SHORTCUT.match(event) && copySelectedRows()) {
                event.consume();
            }
        });
        Button copy = new Button("Копировать строки");
        copy.disableProperty().bind(Bindings.isEmpty(table.getSelectionModel().getSelectedItems()));
        copy.setOnAction(event -> copySelectedRows());
        Button copyHeaders = new Button("Копировать заголовки");
        copyHeaders.setOnAction(event -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(tableHeadersForExcel());
            Clipboard.getSystemClipboard().setContent(content);
        });
        Button diagram = new Button("Диаграмма");
        diagram.visibleProperty().bind(Bindings.createBooleanBinding(
                () -> !Boolean.TRUE.equals(manualMode.getValue()), manualMode));
        diagram.managedProperty().bind(diagram.visibleProperty());
        diagram.disableProperty().bind(rangeCalculation.isNull());
        diagram.setOnAction(event -> showDiagram());
        table.setPlaceholder(new Label("Добавьте высоты для расчёта"));
        VBox.setVgrow(table, Priority.ALWAYS);
        Label duplicateError = new Label("Значение повторяется");
        duplicateError.setTextFill(Color.FIREBRICK);
        duplicateError.visibleProperty().bind(duplicateHeight);
        heightInput.styleProperty().bind(Bindings.when(duplicateHeight)
                .then("-fx-control-inner-background: #ffe5e5; -fx-border-color: firebrick; -fx-border-radius: 3;")
                .otherwise(""));
        Label heightLabel = new Label("Высота");
        heightLabel.setLabelFor(heightInput);
        HBox heightCaption = new HBox(8, heightLabel, duplicateError);
        VBox heightEntry = new VBox(3, heightCaption, heightInput);
        HBox inputControls = new HBox(6, heightEntry, add, remove);
        inputControls.setAlignment(Pos.BOTTOM_LEFT);
        inputControls.visibleProperty().bind(manualMode);
        inputControls.managedProperty().bind(inputControls.visibleProperty());
        Label title = new Label("Результаты расчета");
        title.setMaxWidth(Double.MAX_VALUE);
        title.setAlignment(Pos.CENTER);
        getChildren().addAll(title, inputControls, table, new HBox(6, copyHeaders, copy, diagram));
        manualMode.addListener((observable, previous, manual) -> {
            rangeCalculation.set(null);
            rangeUnits = null;
            table.setItems(manual ? manualRows : FXCollections.observableArrayList());
            configureResultColumns(null);
        });
        configureResultColumns(null);
    }

    /** Формирует нижний ряд заголовков в порядке столбцов таблицы для вставки в Excel. */
    private String tableHeadersForExcel() {
        var headers = new StringJoiner("\t");
        for (TableColumn<HeightRow, ?> column : table.getVisibleLeafColumns()) {
            headers.add(column.getText());
        }
        return headers.toString();
    }

    /** Копирует выбранные строки в порядке таблицы для вставки в Excel. */
    private boolean copySelectedRows() {
        var indices = new ArrayList<>(table.getSelectionModel().getSelectedIndices());
        if (indices.isEmpty()) {
            return false;
        }
        indices.sort(Integer::compareTo);
        // Табуляция разделяет столбцы при вставке, а локальный разделитель сохраняет числовой формат.
        char decimalSeparator = DecimalFormatSymbols.getInstance().getDecimalSeparator();
        var rows = new StringJoiner("\r\n");
        for (int index : indices) {
            var cells = new StringJoiner("\t");
            HeightRow row = table.getItems().get(index);
            for (TableColumn<HeightRow, ?> column : table.getVisibleLeafColumns()) {
                Object value = column.getCellData(row);
                cells.add(value == null ? "" : value.toString().replace('.', decimalSeparator));
            }
            rows.add(cells.toString());
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(rows.toString());
        return Clipboard.getSystemClipboard().setContent(content);
    }

    /** Читает введённую высоту. Для неполного или неверного ввода возвращает NaN. */
    private double parseEnteredHeight() {
        String value = heightInput.getText().trim();
        if (!value.matches("-?(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)")) {
            return Double.NaN;
        }
        return Double.parseDouble(value.replace(',', '.'));
    }

    /** Добавляет новую высоту и сортирует ручной список по возрастанию. */
    private void addHeight() {
        clearResults(true);
        HeightRow row = new HeightRow(Double.parseDouble(heightInput.getText().trim().replace(',', '.')));
        manualRows.add(row);
        TableColumn<HeightRow, ?> height = table.getColumns().get(0).getColumns().get(0);
        height.setSortType(TableColumn.SortType.ASCENDING);
        table.getSortOrder().setAll(List.of(height));
        table.sort();
        table.scrollTo(row);
        heightInput.clear();
        heightInput.requestFocus();
    }

    /** Удаляет расчётные строки и данные диаграмм, сохраняя введённые вручную высоты. */
    void clearResults(boolean manual) {
        if (!hasResults) {
            return;
        }
        rangeCalculation.set(null);
        rangeUnits = null;
        if (!manual) {
            table.getItems().clear();
        }
        configureResultColumns(null);
    }

    /** Отслеживает наличие высот для ручного расчёта. */
    BooleanBinding hasNoManualHeights() {
        return Bindings.isEmpty(manualRows);
    }

    /** Возвращает введённые высоты в порядке строк таблицы. */
    double[] getManualHeights() {
        return manualRows.stream().mapToDouble(row -> row.height).toArray();
    }

    /** Пересчитывает список и текущий ввод при изменении исходной единицы высоты. */
    void convertHeights(DoubleUnaryOperator convert) {
        double enteredHeight = parseEnteredHeight();
        var converted = new ArrayList<HeightRow>();
        for (HeightRow row : manualRows) {
            double value = convert.applyAsDouble(row.height);
            if (Double.isFinite(value)) {
                value = Double.parseDouble(InputOverviewController.formatConvertedInput(value));
            }
            converted.add(new HeightRow(value));
        }
        manualRows.setAll(converted);
        if (Double.isFinite(enteredHeight)) {
            double value = convert.applyAsDouble(enteredHeight);
            if (Double.isFinite(value)) {
                heightInput.setText(InputOverviewController.formatConvertedInput(value));
            }
        }
    }

    /** Показывает расчётные строки с тем же шагом и единицами, что и в Excel. */
    void showResults(Engine calculation, boolean manual) {
        rangeCalculation.set(manual ? null : calculation);
        rangeUnits = manual ? null : units.clone();
        var blocks = calculation.getResults();
        double[][] heights = blocks.get(0);
        if (!manual) {
            // Для диапазона показываем те же строки, которые записываются в Excel с шагом dH.
            var rows = FXCollections.<HeightRow>observableArrayList();
            for (long row = 0; row < heights.length; row += calculation.getOutputRowStep()) {
                HeightRow item = new HeightRow(heights[(int) row][2]);
                item.resultIndex = (int) row;
                rows.add(item);
            }
            table.setItems(rows);
        } else {
            for (int row = 0; row < manualRows.size(); row++) {
                manualRows.get(row).resultIndex = row;
            }
        }
        configureResultColumns(blocks);
    }

    /** Открывает графики Маха и истинной скорости по высотам последнего расчёта диапазона. */
    private void showDiagram() {
        if (rangeCalculation.get() == null) {
            return;
        }
        CheckBox minorGrid = new CheckBox("Дополнительная сетка");
        Tab speedTab = new Tab("Истинная скорость");
        TabPane charts = new TabPane(
                new Tab("Число Маха", createChart("Число Маха", 1, rangeUnits[6],
                        new String[]{"Md", "Mc", "Ma", "Ms"}, minorGrid.selectedProperty())),
                speedTab);
        // Строим второй график при первом открытии его вкладки.
        speedTab.selectedProperty().addListener((observable, previous, selected) -> {
            if (selected && speedTab.getContent() == null) {
                speedTab.setContent(createChart("TAS, " + rangeUnits[2].getUnitName(), 2, rangeUnits[2],
                        new String[]{"Vd", "Vc", "Va", "Vs"}, minorGrid.selectedProperty()));
            }
        });
        charts.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        charts.setPrefSize(760, 480);
        Stage window = new Stage();
        window.initOwner(getScene().getWindow());
        window.initModality(Modality.WINDOW_MODAL);
        window.setTitle("Диаграмма скоростей");
        Button copyImage = new Button("Копировать рисунок");
        copyImage.setOnAction(event -> copyDiagram(charts));
        HBox actions = new HBox(12, copyImage, minorGrid);
        actions.setAlignment(Pos.CENTER_LEFT);
        actions.setPadding(new Insets(8, 10, 8, 10));
        VBox content = new VBox(charts, actions);
        VBox.setVgrow(charts, Priority.ALWAYS);
        Scene scene = new Scene(content);
        scene.getAccelerators().put(COPY_SHORTCUT, () -> copyDiagram(charts));
        window.setScene(scene);
        window.show();
    }

    /** Копирует активную диаграмму с осями и легендой как изображение. */
    private void copyDiagram(TabPane charts) {
        Tab selected = charts.getSelectionModel().getSelectedItem();
        if (selected != null && selected.getContent() != null) {
            copyDiagram(selected.getContent());
        }
    }

    /** Копирует весь график со шкалами и легендой. */
    private void copyDiagram(Node diagram) {
        SnapshotParameters snapshot = new SnapshotParameters();
        snapshot.setFill(Color.WHITE);
        // Двойное разрешение сохраняет читаемость подписей на вставленном рисунке.
        snapshot.setTransform(new Scale(IMAGE_SCALE, IMAGE_SCALE));
        ClipboardContent content = new ClipboardContent();
        content.putImage(diagram.snapshot(snapshot, null));
        Clipboard.getSystemClipboard().setContent(content);
    }

    /** Строит ряды по тем же высотам и в тех же единицах, что и таблица результатов. */
    private StackPane createChart(String xLabel, int column, UnitOutput xUnit, String[] names,
                                  ObservableBooleanValue minorGridVisible) {
        NumberAxis xAxis = new NumberAxis();
        xAxis.setLabel(xLabel);
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Высота, " + rangeUnits[0].getUnitName());
        Path minorGrid = new Path();
        minorGrid.getStyleClass().add("result-chart-minor-grid");
        minorGrid.setManaged(false);
        minorGrid.setMouseTransparent(true);
        minorGrid.visibleProperty().bind(minorGridVisible);
        LineChart<Number, Number> chart = new LineChart<Number, Number>(xAxis, yAxis) {
            {
                // Рисуем вспомогательную сетку под рядами данных.
                getPlotChildren().add(0, minorGrid);
                minorGridVisible.addListener(observable -> requestChartLayout());
            }

            /** Перестраивает сетку по актуальным делениям после изменения размеров диаграммы. */
            @Override
            protected void layoutPlotChildren() {
                super.layoutPlotChildren();
                if (minorGrid.isVisible()) {
                    minorGrid.getElements().clear();
                    addMinorGridLines(minorGrid, xAxis, yAxis.getHeight(), true);
                    addMinorGridLines(minorGrid, yAxis, xAxis.getWidth(), false);
                }
            }
        };
        chart.getStyleClass().add("result-chart");
        chart.setLegendVisible(false);
        chart.setAnimated(false);
        chart.setAxisSortingPolicy(LineChart.SortingPolicy.NONE);
        Engine calculation = rangeCalculation.get();
        var results = calculation.getResults();
        double[][] heights = results.get(0);
        int step = calculation.getOutputRowStep();
        int rowCount = (heights.length - 1) / step + 1;
        int sampleInterval = (rowCount - 1) / CHART_SAMPLE_TARGET + 1;
        chart.setCreateSymbols(heights.length <= step);
        SolverUnitConverter converter = new SolverUnitConverter();
        var seriesList = new ArrayList<XYChart.Series<Number, Number>>();
        for (int index = 0; index < names.length; index++) {
            XYChart.Series<Number, Number> series = new XYChart.Series<>();
            series.setName(names[index]);
            double[][] values = results.get(index + 2);
            for (int sample = 0; sample < rowCount; sample++) {
                int row = sample * step;
                double value = values[row][column];
                if (isChartValue(value) && (sample % sampleInterval == 0 || sample == rowCount - 1
                        || isCurveTransition(values, column, row, step, rowCount))) {
                    double altitude = converter.getSIToUnitOutput(rangeUnits[0], heights[row][0]);
                    double x = converter.getSIToUnitOutput(xUnit, value);
                    series.getData().add(new XYChart.Data<>(x, altitude));
                }
            }
            seriesList.add(series);
        }
        chart.getData().setAll(seriesList);
        return placeLegendInsidePlot(chart);
    }

    /** Сохраняет границы ряда, развороты и переходы на горизонтальные участки при прореживании. */
    private boolean isCurveTransition(double[][] values, int column, int row, int step, int rowCount) {
        if (row == 0 || row / step == rowCount - 1) {
            return true;
        }
        double previous = values[row - step][column];
        double current = values[row][column];
        double next = values[row + step][column];
        return !isChartValue(previous) || !isChartValue(next)
                || Double.compare(current, previous) != Double.compare(next, current);
    }

    /** Проверяет, что значение можно отобразить на графике скорости или Маха. */
    private boolean isChartValue(double value) {
        return value >= 0 && Double.isFinite(value);
    }

    /** Проводит линии по вспомогательным делениям между соседними основными отметками. */
    private void addMinorGridLines(Path grid, NumberAxis axis, double length, boolean vertical) {
        var ticks = axis.getTickMarks();
        int divisions = axis.getMinorTickCount();
        for (int index = 1; index < ticks.size(); index++) {
            double start = axis.getDisplayPosition(ticks.get(index - 1).getValue());
            double end = axis.getDisplayPosition(ticks.get(index).getValue());
            for (int division = 1; division < divisions; division++) {
                double coordinate = start + (end - start) * division / divisions;
                grid.getElements().add(vertical ? new MoveTo(coordinate, 0) : new MoveTo(0, coordinate));
                grid.getElements().add(vertical ? new LineTo(coordinate, length) : new LineTo(length, coordinate));
            }
        }
    }

    /** Размещает легенду внутри области построения с отступом от линий осей. */
    private StackPane placeLegendInsidePlot(LineChart<Number, Number> chart) {
        VBox legend = new VBox(4);
        legend.getStyleClass().add("result-chart-legend");
        legend.setPadding(new Insets(6, 8, 6, 8));
        legend.setManaged(false);
        legend.setMouseTransparent(true);
        for (XYChart.Series<Number, Number> series : chart.getData()) {
            Line sample = new Line(0, 0, 20, 0);
            if (series.getNode() instanceof Shape) {
                Shape seriesLine = (Shape) series.getNode();
                sample.strokeProperty().bind(seriesLine.strokeProperty());
                sample.strokeWidthProperty().bind(seriesLine.strokeWidthProperty());
            }
            HBox item = new HBox(6, sample, new Label(series.getName()));
            item.setAlignment(Pos.CENTER_LEFT);
            legend.getChildren().add(item);
        }
        StackPane view = new StackPane(chart, legend) {
            /** Выравнивает легенду по фактическим границам области после раскладки графика. */
            @Override
            protected void layoutChildren() {
                super.layoutChildren();
                chart.layout();
                Node plot = chart.lookup(".chart-plot-background");
                if (plot == null) {
                    return;
                }
                Bounds area = sceneToLocal(plot.localToScene(plot.getLayoutBounds()));
                Node verticalAxis = chart.lookup(".chart-vertical-zero-line");
                if (verticalAxis instanceof Line && verticalAxis.isVisible()) {
                    Line line = (Line) verticalAxis;
                    // На левой границе помещаем весь штрих нулевой линии внутри графика.
                    line.setTranslateX(0);
                    Bounds stroke = sceneToLocal(line.localToScene(line.getBoundsInLocal()));
                    line.setTranslateX(Math.max(0, area.getMinX() - stroke.getMinX()));
                }
                legend.autosize();
                double x = legendPosition(verticalAxis,
                        area.getMinX(), area.getMaxX(), legend.getWidth(), true);
                double y = legendPosition(chart.lookup(".chart-horizontal-zero-line"),
                        area.getMinY(), area.getMaxY(), legend.getHeight(), false);
                legend.relocate(x, y);
            }

            /** Сдвигает легенду за нулевую линию, если она проходит через её исходное место. */
            private double legendPosition(Node axisLine, double start, double end, double size, boolean vertical) {
                double margin = 10;
                double position = Math.max(start + margin, end - size - margin);
                if (axisLine == null || !axisLine.isVisible() || axisLine.getBoundsInLocal().isEmpty()) {
                    return position;
                }
                Bounds line = sceneToLocal(axisLine.localToScene(axisLine.getBoundsInLocal()));
                double lineStart = vertical ? line.getMinX() : line.getMinY();
                double lineEnd = vertical ? line.getMaxX() : line.getMaxY();
                if (lineStart < position + size + margin && lineEnd > position - margin) {
                    position = Math.max(start + margin, lineStart - size - margin);
                }
                return position;
            }
        };
        view.getStylesheets().add(ManualHeightPane.class.getResource("/fx/result-chart.css").toExternalForm());
        MenuItem copy = new MenuItem("Скопировать");
        copy.setOnAction(event -> copyDiagram(view));
        ContextMenu menu = new ContextMenu(copy);
        view.setOnContextMenuRequested(event -> {
            Node plot = chart.lookup(".chart-plot-background");
            if (plot != null && plot.contains(plot.sceneToLocal(event.getSceneX(), event.getSceneY()))) {
                menu.show(view, event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });
        return view;
    }

    /** Выводит введённые высоты и пустые столбцы либо готовые расчётные блоки. */
    private void configureResultColumns(List<double[][]> blocks) {
        var previousSort = List.copyOf(table.getSortOrder());
        hasResults = blocks != null;
        table.getColumns().clear();
        addResultGroup(hasResults ? blocks.get(0) : null, "Высота",
                new String[]{"Высота", "Высота"}, new UnitOutput[]{units[0], units[1]}, 1, false);
        addResultGroup(hasResults ? blocks.get(1) : null, "Атмосфера",
                new String[]{"Плотность", "Давление", "Температура", "Скорость звука"},
                new UnitOutput[]{units[3], units[4], units[5], units[2]}, -1, false);
        String[] series = {"Vd", "Vc", "Va", "Vs"};
        for (int i = 0; i < series.length; i++) {
            addResultGroup(hasResults ? blocks.get(i + 2) : null, series[i], new String[]{"CAS", "Мах", "TAS", "EAS", "Скоростной напор"},
                    new UnitOutput[]{units[2], units[6], units[2], units[2], units[4]}, -1, true);
        }
        var sortOrder = new ArrayList<TableColumn<HeightRow, ?>>();
        for (var previous : previousSort) {
            for (var column : table.getVisibleLeafColumns()) {
                if (previous.getId().equals(column.getId())) {
                    column.setSortType(previous.getSortType());
                    sortOrder.add(column);
                    break;
                }
            }
        }
        table.getSortOrder().setAll(sortOrder);
    }

    /** Создаёт группу столбцов и форматирует результат при отображении ячейки. */
    private void addResultGroup(double[][] values, String title, String[] names, UnitOutput[] units,
                                int alreadyConvertedColumn, boolean speedBlock) {
        SolverUnitConverter converter = new SolverUnitConverter();
        TableColumn<HeightRow, String> group = new TableColumn<>(title);
        for (int column = 0; column < names.length; column++) {
            int index = column;
            UnitOutput unit = units[column];
            String numberFormat = "%." + unit.getUnitPrecision() + "f";
            String header = unit == UnitOutput.Dimensionless_Mach ? names[column] : names[column] + ", " + unit.getUnitName();
            TableColumn<HeightRow, String> result = new TableColumn<>(header);
            result.setId(title + ":" + column);
            boolean inputHeight = values == null && alreadyConvertedColumn == 1 && column == 0;
            // До расчёта первая колонка высоты показывает исходный ввод и его единицу.
            if (inputHeight) {
                result.textProperty().bind(Bindings.concat("Высота, ", inputUnit));
            }
            result.setComparator((first, second) -> compareResultValues(first, second, result.getSortType()));
            result.setPrefWidth(Math.max(95, 8 * header.length()));
            result.setCellValueFactory(cell -> {
                int row = cell.getValue().resultIndex;
                if (values == null || row < 0) {
                    String text = inputHeight ? Double.toString(cell.getValue().height) : "";
                    return new ReadOnlyStringWrapper(text);
                }
                double value = values[row][index];
                if (speedBlock && value < 0) {
                    return new ReadOnlyStringWrapper("—");
                }
                // Высота в футах уже преобразована при заполнении блока высот.
                double converted = index == alreadyConvertedColumn ? value : converter.getSIToUnitOutput(unit, value);
                double rounded = Precision.round(converted, unit.getUnitPrecision());
                return new ReadOnlyStringWrapper(String.format(Locale.ROOT, numberFormat, rounded));
            });
            group.getColumns().add(result);
        }
        table.getColumns().add(group);
    }

    /** Сравнивает числа и ставит отсутствующие результаты в конец при любом направлении сортировки. */
    private int compareResultValues(String first, String second, TableColumn.SortType direction) {
        boolean firstMissing = first == null || first.isEmpty() || first.equals("—");
        boolean secondMissing = second == null || second.isEmpty() || second.equals("—");
        if (firstMissing || secondMissing) {
            int order = Boolean.compare(firstMissing, secondMissing);
            return direction == TableColumn.SortType.DESCENDING ? -order : order;
        }
        return Double.compare(Double.parseDouble(first), Double.parseDouble(second));
    }
}
