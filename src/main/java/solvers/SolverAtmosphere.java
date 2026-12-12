package solvers;

import enums.UnitInput;
import enums.UnitOutput;
import models.ModelAtmosphere;

/**
 * Модуль рассчета параметров атмосферы.
 * Параметры считаются в единицах СИ.
 * Последнее изменение - 10/2021
 */

public class SolverAtmosphere {

   private ModelAtmosphere atmParamCalc = new ModelAtmosphere();

   /** Заполняет блок высот в метрах, футах и исходной единице. */
   public void getAltitude(double[][] dataArray, int[] columns, double[] heights,
                           SolverUnitConverter converter, UnitInput inputUnit) {
       for (int row = 0; row < heights.length; row++) {
           double meters = converter.getUnitInputToSI(inputUnit, heights[row]);
           dataArray[row][columns[0]] = meters;
           dataArray[row][columns[1]] = converter.getSIToUnitOutput(UnitOutput.Foot, meters);
           dataArray[row][columns[2]] = heights[row];
       }
   }
    // расчет параметров атмосферы в отдельном блоке.
    // dataArray - массив в который пишутся параметры атмосферы; dataAltitude - массив из которого берутся высоты
    public void getAtmParam(double[][] dataArray, double[][] dataAltitude, int[] internalOffsetsAltitude, int[] internalOffsetsAtmParam) {

        for (int row = 0; row <= dataArray.length - 1; row++) {

            // установка высоты для которой рассчитываются параметры
            this.atmParamCalc.setAltitude(dataAltitude[row][internalOffsetsAltitude[0]]);

            // расчет плотности
            dataArray[row][internalOffsetsAtmParam[0]] = this.atmParamCalc.getDens();

            // расчет атмосферного давления
            dataArray[row][internalOffsetsAtmParam[1]] = this.atmParamCalc.getPressStatic();

            // расчет атмосферного температуры
            dataArray[row][internalOffsetsAtmParam[2]] = this.atmParamCalc.getTemp();

            // расчет корости звука
            dataArray[row][internalOffsetsAtmParam[3]] = this.atmParamCalc.getSoundVel();
        }
    }

}
