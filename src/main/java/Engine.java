import enums.UnitInput;
import enums.UnitOutput;
import exportexcel.ExportChart;
import exportexcel.ExportData;
import exportexcel.ExportHeading;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import solvers.SolverAtmosphere;
import solvers.SolverUnitConverter;
import solvers.SolverVelocity;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;

public class Engine {

    // конструктор
    public Engine (int[] settingLimitType, ArrayList <int[]> listInternalOffsets, double[] inputAltitude, double[] inputVelocity,
                   UnitOutput[] unitOutput, UnitInput[] unitInput)

    {
        this.settingLimitType = settingLimitType;
        this.listInternalOffsets = listInternalOffsets;
        this.inputAltitude = inputAltitude;
        this.unitOutput = unitOutput;
        this.unitInput = unitInput;
        this.inputVelocity = inputVelocity;
    }

    // сокровищница
    private final int[] settingLimitType;                                                                               // хранилище общих настроек
    private final ArrayList <int[]> listInternalOffsets;                                                                // ранилище внутренних смещений
    private final ArrayList <double[][]> listData = new ArrayList();                                                    // хранилище данных
    private final double[] inputAltitude;
    private final UnitOutput[] unitOutput;
    private final UnitInput[] unitInput;
    private final double[] inputVelocity;

    // вспомогательные переменные
    private int outputRowStep;
    private int[] rowEndIndex = new int[] {0, 0, 0, 0};                                                                 // счетчик индексов строк, на которых остановился экспорт скорости

    // конвертер единиц измерения
    SolverUnitConverter unitConverter = new SolverUnitConverter();                                                      // конвертер единиц измерения

    /**
     * Рассчитывает параметры атмосферы и скорости для каждой высоты с учётом предельных чисел Маха.
     */
    protected void dataArray (double[] inputMaxM, double[] manualHeights) {

        // все что нужно для рассчетов
        SolverVelocity solverVelocity = new SolverVelocity();                                                           // решатели
        SolverAtmosphere solverAtmosphere = new SolverAtmosphere();

        // Переводим исходные скорости в м/с.
        UnitInput velocityUnit = this.unitInput[1];
        double[] velocityInSi = new double[this.inputVelocity.length];
        for (int i = 0; i < velocityInSi.length; i++) {
            velocityInSi[i] = this.unitConverter.getUnitInputToSI(velocityUnit, this.inputVelocity[i]);
        }


        double step = unitInput[0] == UnitInput.Kilometer ? 0.001 : 1.0;
        double[] heights = manualHeights == null ? createHeightGrid(step) : manualHeights;
        int rowsPerUnit = unitInput[0] == UnitInput.Kilometer ? 1000 : 1;
        outputRowStep = manualHeights == null ? (int) (inputAltitude[2] * rowsPerUnit) : 1;
        if (heights.length == 0 || outputRowStep < 1) {
            throw new IllegalArgumentException("Добавьте высоту или увеличьте шаг dH.");
        }
        // создание массивов
        double[][] blank = new double[0][0];                                                                            // заглушка
        double[][] dataAltitude = new double[heights.length][this.listInternalOffsets.get(0).length];                // массив для хранения высот
        double[][] dataAtmParam = new double[heights.length][this.listInternalOffsets.get(1).length];                // массив для хранения параметров атмосферы
        double[][] dataVelocityVd = new double[heights.length][this.listInternalOffsets.get(2).length];              // массив для скорости Vd
        double[][] dataVelocityVc = new double[heights.length][this.listInternalOffsets.get(2).length];              // массив для скорости Vc
        double[][] dataVelocityVa = new double[heights.length][this.listInternalOffsets.get(2).length];              // массив для скорости Va
        double[][] dataVelocityVs = new double[heights.length][this.listInternalOffsets.get(2).length];              // массив для скорости Vs

        // скинули в хранилище
        this.listData.clear();
        this.listData.add(dataAltitude);
        this.listData.add(dataAtmParam);
        this.listData.add(dataVelocityVd);
        this.listData.add(dataVelocityVc);
        this.listData.add(dataVelocityVa);
        this.listData.add(dataVelocityVs);

        // записали высоты
        solverAtmosphere.getAltitude(dataAltitude, listInternalOffsets.get(0), heights, unitConverter, unitInput[0]);
        // записали атмосферу
        solverAtmosphere.getAtmParam(this.listData.get(1), this.listData.get(0), this.listInternalOffsets.get(0), this.listInternalOffsets.get(1));        // аргументы метода: 0 - массив в который пишутся параметры; 1 - параметры, необходимые для расчетов
        // записали скорость Vd
        solverVelocity.getVelocity(this.listData.get(2), this.listData.get(1), this.listInternalOffsets, velocityInSi[0], inputMaxM[0], this.settingLimitType[0], blank);
        // записали скорость Vc
        solverVelocity.getVelocity(this.listData.get(3), this.listData.get(1), this.listInternalOffsets, velocityInSi[1], inputMaxM[1], this.settingLimitType[1], blank);
        // записали скорость Va
        solverVelocity.getVelocity(this.listData.get(4), this.listData.get(1), this.listInternalOffsets, velocityInSi[2], inputMaxM[1], this.settingLimitType[2], dataVelocityVc);
        // записали скорость Vs
        solverVelocity.getVelocity(this.listData.get(5), this.listData.get(1), this.listInternalOffsets, velocityInSi[3], -1.0f, this.settingLimitType[3], blank);


    }

    /** Формирует высоты с прежним шагом расчётной сетки. */
    private double[] createHeightGrid(double step) {
        int intervals = (int) Math.ceil((Math.abs(inputAltitude[0]) + Math.abs(inputAltitude[1])) / step);
        double[] heights = new double[intervals + 1];
        double offset = 0;
        for (int row = 0; row < heights.length; row++) {
            heights[row] = inputAltitude[0] + offset;
            offset += step;
        }
        return heights;
    }

    /** Возвращает расчётные блоки для отображения в таблице. */
    ArrayList<double[][]> getResults() {
        return listData;
    }

    /** Возвращает интервал между строками результата в расчётном массиве. */
    int getOutputRowStep() {
        return outputRowStep;
    }
    /**
     * Формирует книгу Excel во временном файле и переносит её по выбранному пути после завершения записи.
     *
     * @throws IOException если книгу не удалось сохранить
     */
    protected void exportExcel(String path) throws IOException {
        Path destination = Path.of(path).toAbsolutePath();
        Path temporary = Files.createTempFile(destination.getParent(), "vhdiagram-", ".tmp");
        boolean saved = false;
        try {
            try (XSSFWorkbook dataBook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(temporary)) {
                populateWorkbook(dataBook);
                dataBook.write(out);
            }

            try {
                Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
            }
            saved = true;
        } finally {
            if (!saved) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    /**
     * Добавляет в книгу лист с таблицей расчётных данных и двумя диаграммами.
     */
    private void populateWorkbook(XSSFWorkbook dataBook) {
        XSSFSheet sheet = dataBook.createSheet("V-H");                                                         // создание листа с названием V-H

        // вспомогательные переменные
        int localVerticalOffset = 3;                                                                                    // смещение таблицы с данными относительно заголовка
        int globalVerticalOffset = 26;                                                                                  // глобальное смещение всей таблицы, включая заголовок, по вертикали

        // экспорт заголовка
        ExportHeading heading = new ExportHeading();
        heading.exportHeading(dataBook, sheet, this.listData, this.listInternalOffsets, globalVerticalOffset, this.unitOutput);

        // экспорт данных
        ExportData data = new ExportData();
        data.exportData(dataBook, sheet, this.listData, this.listInternalOffsets, globalVerticalOffset, localVerticalOffset,
                outputRowStep, this.rowEndIndex, this.unitOutput, this.unitConverter);

        // отрисовка графиков
        ExportChart chart = new ExportChart();
        chart.Chart(sheet, listInternalOffsets, globalVerticalOffset, localVerticalOffset, this.rowEndIndex, this.listData, this.unitOutput);
    }

}
