const element = document.getElementById('es-manage-chart');
const bigElement = document.getElementById('es-manage-chart-big');
const detail = document.getElementById('es-manage-chart-detail');

if (element && bigElement && detail && element.dataset.chartConfig) {
    const option = JSON.parse(element.dataset.chartConfig);
    // padAngle is supported by ECharts 6 but absent from echarts-java 1.1.1.
    if (option.series[0].type === 'pie') {
        option.series[0].padAngle = 3;
    }
    option.tooltip = {show: false};
    option.legend = {show: false};
    option.series[0].radius = ['45%', '90%'];
    option.series[0].center = ['50%', '50%'];
    option.series[0].silent = true;
    const chart = echarts.init(element);
    chart.setOption(option);
    let detailChart = null;
    detail.addEventListener('shown.bs.modal', () => {
        if (detailChart === null) {
            detailChart = echarts.init(bigElement);
            const detailOption = JSON.parse(bigElement.dataset.chartConfig);
            detailOption.series[0].padAngle = 3;
            detailChart.setOption(detailOption);
            new ResizeObserver(() => detailChart.resize()).observe(bigElement);
        }
        detailChart.resize();
    });
}
