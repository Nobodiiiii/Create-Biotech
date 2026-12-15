// Independent of the example data pack. A cartographer unlocks these conversions.
BiocomputerEvents.definitions(event => {
  event.category('example:calibration', {
    name: '校准',
    icon: 'minecraft:compass',
    color: '#547594',
    order: 350,
    literals: ['number']
  })
  event.library('example:calibration', {
    name: '校准库',
    providers: ['minecraft:cartographer']
  })
  event.block('example:scale', {
    category: 'example:calibration',
    library: 'example:calibration',
    name: '百分比转信号',
    label: '将 {1} % 换算为信号，{mode}',
    shape: 'reporter',
    result: 'number',
    operation: 'create_biotech:expression',
    inputs: [{ id: 'percent', type: 'number', default: 50 }],
    modes: [
      { id: 'round', caption: '四舍五入', expression: scale('round') },
      { id: 'floor', caption: '向下取整', expression: scale('floor') }
    ]
  })

  function scale(rounding) {
    return {
      op: 'create_biotech:' + rounding,
      args: [{
        op: 'create_biotech:map_range',
        args: [{ op: 'create_biotech:clamp', args: [{ input: 'percent' }, 0, 100] }, 0, 100, 0, 15]
      }]
    }
  }
})
