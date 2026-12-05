package solvers;

import models.ModelVelocity;
import java.util.ArrayList;

public class SolverVelocity {

    /**
     * Рассчитывает CAS, число Маха, TAS, EAS и скоростной напор по отдельным этапам.
     * Индексы столбцов определяются один раз перед циклами расчёта.
     */
    public void getVelocity(double[][] dataVelocity, double[][] dataAtmParam, ArrayList<int[]> listInternalOffsets,
                            double inputVelocity, double maxM, int serviceLimitType, double [][] blockCompare) {

        ModelVelocity velocityCalc = new ModelVelocity();

        // Получаем индексы столбцов атмосферы и скоростей для всех этапов расчёта.
        int[] atmosphereOffsets = listInternalOffsets.get(1); // Индексы столбцов в блоке параметров атмосферы.
        int[] velocityOffsets = listInternalOffsets.get(2);   // Индексы столбцов в каждом блоке скоростей.

        int densityColumn = atmosphereOffsets[0];       // Плотность воздуха, кг/м³.
        int pressureColumn = atmosphereOffsets[1];     // Статическое давление, Па.
        int soundVelocityColumn = atmosphereOffsets[3]; // Скорость звука, м/с.

        int casColumn = velocityOffsets[0];            // Калиброванная скорость CAS, м/с.
        int machColumn = velocityOffsets[1];           // Число Маха, безразмерная величина.
        int tasColumn = velocityOffsets[2];            // Истинная скорость TAS, м/с.
        int easColumn = velocityOffsets[3];            // Эквивалентная скорость EAS, м/с.
        int dynamicPressureColumn = velocityOffsets[4]; // Скоростной напор, Па.

        // V (cas), м/с
        for (int row = 0; row <= dataVelocity.length - 1; row++) {
            dataVelocity[row][casColumn] = inputVelocity;
        }

        // M
        for (int row = 0; row <= dataVelocity.length - 1; row++) {

            // Ms (без верхнего ограничения по маху)
            if (serviceLimitType == 0) {
                dataVelocity[row][machColumn] = velocityCalc.getVcasToMach(dataAtmParam[row][pressureColumn], inputVelocity);
            }

            // Md, Mc (директивное ограничение максимальным махом)
            if (serviceLimitType == 1) {
                double Md = velocityCalc.getVcasToMach(dataAtmParam[row][pressureColumn], inputVelocity);
                dataVelocity[row][machColumn] = Math.min(Md, maxM);
            }

            // Ma (ограничение другим махом)
            if (serviceLimitType == 2) {
                double Ma = velocityCalc.getVcasToMach(dataAtmParam[row][pressureColumn], inputVelocity);
                // сравниваются два маха - Ma и другой из любого из блоков скоростей (blockCompare) для одноименных высот. Если Ma превышает ограничение, то обращается в -1
                if (Ma <= blockCompare[row][machColumn]) {
                    dataVelocity[row][machColumn] = Ma;
                } else {
                    dataVelocity[row][machColumn] = -1.0;
                }
            }
        }

        // V (tas), м/с
        for (int row = 0; row <= dataVelocity.length - 1; row++) {
            // если M=-1, то его производные - V(tas), V(eas), q (и дополнительно V(cas)) обращаются в -1. иначе считаются нормально
            if (dataVelocity[row][machColumn] <= 0.0){
                dataVelocity[row][tasColumn] = -1.0;
            } else {
                dataVelocity[row][tasColumn] = velocityCalc.getMachToVtas(dataAtmParam[row][soundVelocityColumn], dataVelocity[row][machColumn]);
            }
        }

        // V (eas), м/с
        for (int row = 0; row <= dataVelocity.length - 1; row++) {
            if (dataVelocity[row][machColumn] <= 0.0){
                dataVelocity[row][easColumn] = -1.0;
            } else {
                dataVelocity[row][easColumn] = velocityCalc.getVtasToVeas(dataAtmParam[row][densityColumn], dataVelocity[row][tasColumn]);
            }
        }

        // q, Па
        for (int row = 0; row <= dataVelocity.length - 1; row++) {
            if (dataVelocity[row][machColumn] <= 0.0){
                dataVelocity[row][casColumn] = -1.0;
                dataVelocity[row][dynamicPressureColumn] = -1.0;
            } else {
                dataVelocity[row][dynamicPressureColumn] = velocityCalc.getDynPress(dataAtmParam[row][densityColumn], dataVelocity[row][tasColumn]);
            }
        }

    }



}











